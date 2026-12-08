package com.vibelocal.app.data

/**
 * `SKILL.md` frontmatter: render + parse (port of the reference
 * `src-tauri/src/core/skills/manifest.rs`).
 *
 * A skill file is YAML frontmatter (`name`, `description`, `version`,
 * `requires_tools`, `requires_scripts`, `dangerous`, `platforms`) +
 * the instructions body:
 *
 * ```text
 * ---
 * name: weekly-report
 * description: Weekly report
 * version: 0.0.0
 * ---
 * Summarize recent work.
 * ```
 *
 * The reference parses with serde_yaml (full YAML). This is a
 * deliberate subset, enough for the frontmatter the reference itself
 * writes and for hand-written skill files: flat `key: value` mappings,
 * flow lists (`[a, b]`), block lists (`- item`), single/double-quoted
 * scalars, `true`/`false`/`null`. Anything else — block scalars (`|`),
 * nested maps, anchors, multi-line quoted scalars — fails closed with
 * an "Invalid YAML frontmatter" error rather than being misparsed.
 * Validation rules and error strings mirror `manifest.rs` exactly
 * (see [parseSkillMarkdown]); the one deliberate wording difference
 * is unknown keys, where serde_yaml's message names the expected keys
 * and this reports the offending key.
 *
 * The Rust oracle is `crates/vibe-local-agent` (its docs carry the
 * full frontmatter rules); the parse behaviour here is checked by the
 * kotlin-check harness in `~/workspace/.scratch/ra-orig-agent/`.
 */

data class ParsedSkillFile(
    val name: String,
    val description: String,
    val version: String,
    val requiresTools: List<String>,
    val requiresScripts: List<String>,
    val dangerous: Boolean,
    /** Null when the manifest omits `platforms` (compatible everywhere). */
    val platforms: List<String>?,
    val body: String,
)

/** Name rule from `manifest.rs`: kebab-case, 2–64 chars, alnum ends. */
fun isValidSkillName(name: String): Boolean {
    if (name.length !in 2..64) return false
    if (!name.first().isAsciiLowerAlnum() || !name.last().isAsciiLowerAlnum()) return false
    return name.all { it.isAsciiLowerAlnum() || it == '-' }
}

private fun Char.isAsciiLowerAlnum(): Boolean =
    (this in 'a'..'z') || (this in '0'..'9')

/**
 * Renders a skill file in the reference's `create` format, with the
 * full frontmatter the reference's `update` preserves: `version`,
 * `requires_tools` / `requires_scripts` (block lists, only when
 * non-empty), `dangerous` (only when true) and `platforms` (only when
 * set). A render with default fields is byte-identical to the old
 * create format (`name` / `description` / `version: 0.0.0`).
 */
fun renderSkillMarkdown(
    name: String,
    description: String,
    instructions: String,
    version: String = "0.0.0",
    requiresTools: List<String> = emptyList(),
    requiresScripts: List<String> = emptyList(),
    dangerous: Boolean = false,
    platforms: List<String>? = null,
): String {
    val out = StringBuilder()
    out.append("---\nname: $name\ndescription: ${yamlDoubleQuoted(description)}\n")
    out.append("version: $version\n")
    if (requiresTools.isNotEmpty()) {
        out.append("requires_tools:\n")
        for (tool in requiresTools) out.append("  - ${yamlPlainOrQuoted(tool)}\n")
    }
    if (requiresScripts.isNotEmpty()) {
        out.append("requires_scripts:\n")
        for (script in requiresScripts) out.append("  - ${yamlPlainOrQuoted(script)}\n")
    }
    if (dangerous) out.append("dangerous: true\n")
    if (platforms != null) {
        out.append("platforms: [${platforms.joinToString(", ")}]\n")
    }
    out.append("---\n$instructions\n")
    return out.toString()
}

/**
 * A list entry as the reference's own writer would emit it: plain
 * when it is a safe plain scalar, double-quoted otherwise (a tool
 * name like `os.fs.read` is plain; a script path with a space or a
 * `#` needs quotes).
 */
internal fun yamlPlainOrQuoted(value: String): String {
    val safe = value.isNotEmpty() &&
        value.none { it.isISOControl() || it == '\n' } &&
        value.first() !in "-?:,[]{}#&*!|>'\"%@`" &&
        !value.contains(": ") && !value.contains(" #") &&
        value.trim() == value
    return if (safe) value else yamlDoubleQuoted(value)
}

/** A double-quoted YAML scalar (what serde_yaml emits for tricky text). */
internal fun yamlDoubleQuoted(value: String): String {
    val out = StringBuilder("\"")
    for (ch in value) {
        when (ch) {
            '\\' -> out.append("\\\\")
            '"' -> out.append("\\\"")
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\t' -> out.append("\\t")
            else -> {
                if (ch.isISOControl()) {
                    out.append("\\u%04x".format(ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
    }
    return out.append('"').toString()
}

private const val MAX_DESCRIPTION_CHARS = 512
private const val MAX_VERSION_CHARS = 64
private const val MAX_REQUIREMENTS = 32
private const val MAX_REQUIREMENT_CHARS = 128

private val KNOWN_FIELDS =
    setOf("name", "description", "version", "requires_tools", "requires_scripts", "dangerous", "platforms")

/**
 * Parses a `SKILL.md` file. Returns the manifest + body, or a
 * `Result.failure` with the reference's error message on any problem.
 */
fun parseSkillMarkdown(content: String): Result<ParsedSkillFile> {
    val normalized = content.replace("\r\n", "\n")
    val rest = normalized.removePrefix("---\n").takeIf { it.length != normalized.length }
        ?: return Result.failure(
            IllegalArgumentException("SKILL.md must start with YAML frontmatter delimited by ---")
        )
    val closing = rest.indexOf("\n---")
    if (closing < 0) {
        return Result.failure(
            IllegalArgumentException("SKILL.md frontmatter is not closed with ---")
        )
    }
    val yaml = rest.substring(0, closing)
    val body = rest.substring(closing + "\n---".length).trimStart('\n')

    val fields = try {
        parseFrontmatterMapping(yaml)
    } catch (e: IllegalArgumentException) {
        return Result.failure(IllegalArgumentException("Invalid YAML frontmatter: ${e.message}"))
    }

    val issues = mutableListOf<String>()
    val name = requiredString(fields, "name", issues)
    if (name.isNotEmpty() && !isValidSkillName(name)) {
        issues += "`name` must be kebab-case (a-z, 0-9, '-'), 2-64 chars, not start/end with '-'"
    }
    val description = requiredString(fields, "description", issues)
    val version = optionalString(fields, "version", issues)
        ?.takeIf { it.isNotEmpty() } ?: "0.0.0"
    val requiresTools = stringList(fields, "requires_tools", issues)
    val requiresScripts = stringList(fields, "requires_scripts", issues)
    validateOneLine(description, "description", MAX_DESCRIPTION_CHARS, issues)
    validateOneLine(version, "version", MAX_VERSION_CHARS, issues)
    validateStringList(requiresTools, "requires_tools", issues)
    validateStringList(requiresScripts, "requires_scripts", issues)
    val dangerous = optionalBool(fields, "dangerous", issues) ?: false
    val platforms = platformList(fields, issues)

    if (issues.isNotEmpty()) {
        return Result.failure(
            IllegalArgumentException("Invalid SKILL.md frontmatter: ${issues.joinToString("; ")}")
        )
    }
    return Result.success(
        ParsedSkillFile(
            name = name,
            description = description,
            version = version,
            requiresTools = requiresTools,
            requiresScripts = requiresScripts,
            dangerous = dangerous,
            platforms = platforms,
            body = body,
        )
    )
}

private sealed interface YamlValue {
    data class Scalar(val text: String) : YamlValue
    data class Bool(val value: Boolean) : YamlValue
    object Null : YamlValue
    data class StrList(val items: List<String>) : YamlValue
}

/** Parses the flat frontmatter mapping; throws on YAML it cannot model. */
private fun parseFrontmatterMapping(yaml: String): Map<String, YamlValue> {
    val fields = linkedMapOf<String, YamlValue>()
    val lines = yaml.lines()
    var i = 0
    while (i < lines.size) {
        val raw = lines[i]
        i++
        val line = raw.trimEnd()
        if (line.isBlank() || line.trimStart().startsWith("#")) continue
        if (line.startsWith(" ") || line.startsWith("\t")) {
            throw IllegalArgumentException("unexpected indentation in frontmatter")
        }
        if (line.trimStart().startsWith("- ")) {
            throw IllegalArgumentException("list entry without a key in frontmatter")
        }
        val colon = line.indexOf(':')
        if (colon < 0) {
            throw IllegalArgumentException("expected `key: value` in frontmatter, got `$line`")
        }
        val key = line.substring(0, colon).trim()
        if (key.isEmpty() || key !in KNOWN_FIELDS) {
            throw IllegalArgumentException("`$key` is not a known frontmatter field")
        }
        if (key in fields) {
            throw IllegalArgumentException("duplicate field `$key` in frontmatter")
        }
        var value = line.substring(colon + 1).trim()
        if (value.isEmpty()) {
            // A block list may follow (`key:` then indented `- item` lines).
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val itemLine = lines[i]
                val stripped = itemLine.trimStart()
                if (!stripped.startsWith("- ")) break
                if (itemLine.startsWith(" ") || itemLine.startsWith("\t")) {
                    val parsed = parseScalar(stripped.removePrefix("- ").trim(), "list entry")
                    if (parsed !is YamlValue.Scalar) {
                        throw IllegalArgumentException("list entries must be strings")
                    }
                    items += parsed.text
                    i++
                } else {
                    break
                }
            }
            fields[key] = if (items.isEmpty()) YamlValue.Null else YamlValue.StrList(items)
            continue
        }
        fields[key] = parseScalar(stripTrailingComment(value), key)
    }
    return fields
}

/** Strips a ` # comment` tail outside quotes and flow collections. */
private fun stripTrailingComment(value: String): String {
    var quote: Char? = null
    var depth = 0
    var i = 0
    while (i < value.length) {
        val ch = value[i]
        if (quote != null) {
            if (ch == '\\' && quote == '"') i++
            else if (ch == quote) quote = null
        } else if (ch == '"' || ch == '\'') {
            quote = ch
        } else if (ch == '[') {
            depth++
        } else if (ch == ']') {
            depth--
        } else if (ch == '#' && depth == 0 && i > 0 && value[i - 1] == ' ') {
            return value.substring(0, i).trimEnd()
        }
        i++
    }
    return value
}

private fun parseScalar(raw: String, field: String): YamlValue {
    if (raw.startsWith('"')) {
        return YamlValue.Scalar(unescapeDoubleQuoted(scanQuoted(raw, '"', field)))
    }
    if (raw.startsWith('\'')) {
        val inner = scanQuoted(raw, '\'', field)
        return YamlValue.Scalar(inner.replace("''", "'"))
    }
    if (raw.startsWith('[')) {
        if (!raw.endsWith(']')) {
            throw IllegalArgumentException("unterminated list for `$field`")
        }
        val inner = raw.substring(1, raw.length - 1).trim()
        if (inner.isEmpty()) return YamlValue.StrList(emptyList())
        val items = splitFlowList(inner).map { parseScalar(it.trim(), field) }
        return YamlValue.StrList(items.map {
            when (it) {
                is YamlValue.Scalar -> it.text
                else -> throw IllegalArgumentException("`$field` entries must be strings")
            }
        })
    }
    return when (raw) {
        "true" -> YamlValue.Bool(true)
        "false" -> YamlValue.Bool(false)
        "null", "~" -> YamlValue.Null
        else -> YamlValue.Scalar(raw)
    }
}

private fun splitFlowList(inner: String): List<String> {
    val items = mutableListOf<String>()
    val current = StringBuilder()
    var quote: Char? = null
    var i = 0
    while (i < inner.length) {
        val ch = inner[i]
        if (quote != null) {
            current.append(ch)
            if (ch == quote) quote = null
            if (ch == '\\' && quote == '"' && i + 1 < inner.length) {
                current.append(inner[i + 1])
                i++
            }
        } else if (ch == '"' || ch == '\'') {
            quote = ch
            current.append(ch)
        } else if (ch == ',') {
            items += current.toString()
            current.clear()
        } else {
            current.append(ch)
        }
        i++
    }
    if (quote != null) throw IllegalArgumentException("unterminated quoted string in list")
    items += current.toString()
    return items
}

/** Returns the inner text of a quoted scalar, escape-aware. */
private fun scanQuoted(raw: String, quote: Char, field: String): String {
    var i = 1
    while (i < raw.length) {
        val ch = raw[i]
        if (quote == '"' && ch == '\\') {
            i += 2
            continue
        }
        if (ch == quote) {
            if (quote == '\'' && i + 1 < raw.length && raw[i + 1] == '\'') {
                i += 2
                continue
            }
            if (i != raw.length - 1) {
                throw IllegalArgumentException("unexpected text after quoted string for `$field`")
            }
            return raw.substring(1, i)
        }
        i++
    }
    throw IllegalArgumentException("unterminated quoted string for `$field`")
}

private fun unescapeDoubleQuoted(raw: String): String {
    val out = StringBuilder()
    var i = 0
    while (i < raw.length) {
        val ch = raw[i]
        if (ch != '\\') {
            out.append(ch)
            i++
            continue
        }
        if (i + 1 >= raw.length) throw IllegalArgumentException("dangling escape in quoted string")
        when (raw[i + 1]) {
            '\\' -> out.append('\\')
            '"' -> out.append('"')
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            't' -> out.append('\t')
            '0' -> out.append('\u0000')
            'u' -> {
                val hex = raw.substring(i + 2, minOf(i + 6, raw.length))
                if (hex.length != 4) throw IllegalArgumentException("bad \\u escape in quoted string")
                out.append(hex.toIntOrNull(16)?.toChar() ?: throw IllegalArgumentException("bad \\u escape in quoted string"))
                i += 4
            }
            else -> throw IllegalArgumentException("unknown escape in quoted string")
        }
        i += 2
    }
    return out.toString()
}

private fun requiredString(
    fields: Map<String, YamlValue>,
    field: String,
    issues: MutableList<String>,
): String {
    val value = optionalString(fields, field, issues)
    if (value.isNullOrEmpty()) {
        issues += "`$field` is required and must be a non-empty string"
        return ""
    }
    return value
}

private fun optionalString(
    fields: Map<String, YamlValue>,
    field: String,
    issues: MutableList<String>,
): String? {
    return when (val value = fields[field]) {
        null, YamlValue.Null -> null
        is YamlValue.Scalar -> {
            if (looksLikeNonStringScalar(value.text)) {
                issues += "`$field` must be a string"
                null
            } else {
                value.text.trim()
            }
        }
        else -> {
            issues += "`$field` must be a string"
            null
        }
    }
}

/** Plain scalars YAML would type as number/bool/null, not a string. */
private fun looksLikeNonStringScalar(text: String): Boolean {
    return text.matches(
        Regex("[-+]?[0-9]+(\\.[0-9]*)?([eE][-+]?[0-9]+)?|0x[0-9a-fA-F]+|\\.inf|\\.nan|true|false|null|~")
    )
}

private fun optionalBool(
    fields: Map<String, YamlValue>,
    field: String,
    issues: MutableList<String>,
): Boolean? {
    return when (val value = fields[field]) {
        null, YamlValue.Null -> null
        is YamlValue.Bool -> value.value
        else -> {
            issues += "`$field` must be a boolean"
            null
        }
    }
}

private fun stringList(
    fields: Map<String, YamlValue>,
    field: String,
    issues: MutableList<String>,
): List<String> {
    val value = fields[field] ?: return emptyList()
    if (value is YamlValue.Null) return emptyList()
    if (value !is YamlValue.StrList) {
        issues += "`$field` must be a list of strings"
        return emptyList()
    }
    val result = mutableListOf<String>()
    for (item in value.items) {
        val trimmed = item.trim()
        if (trimmed.isEmpty()) {
            issues += "`$field` entries must be non-empty strings"
        } else if (trimmed !in result) {
            result += trimmed
        }
    }
    return result
}

private fun validateOneLine(
    value: String,
    field: String,
    maxChars: Int,
    issues: MutableList<String>,
) {
    if (value.any { it.isISOControl() }) {
        issues += "`$field` must be a single line without control characters"
    }
    if (value.codePointCount(0, value.length) > maxChars) {
        issues += "`$field` must be at most $maxChars characters"
    }
}

private fun validateStringList(
    values: List<String>,
    field: String,
    issues: MutableList<String>,
) {
    if (values.size > MAX_REQUIREMENTS) {
        issues += "`$field` must contain at most $MAX_REQUIREMENTS entries"
    }
    for (value in values) {
        validateOneLine(value, field, MAX_REQUIREMENT_CHARS, issues)
    }
}

private fun platformList(
    fields: Map<String, YamlValue>,
    issues: MutableList<String>,
): List<String>? {
    val value = fields["platforms"] ?: return null
    if (value is YamlValue.Null) return null
    if (value !is YamlValue.StrList) {
        issues += "`platforms` must be a list of strings (darwin/linux/win32)"
        return null
    }
    val result = mutableListOf<String>()
    for (item in value.items) {
        val trimmed = item.trim()
        if (trimmed !in listOf("darwin", "linux", "win32")) {
            issues += "`platforms` entries must be one of darwin, linux, win32"
        } else if (trimmed !in result) {
            result += trimmed
        }
    }
    return result
}
