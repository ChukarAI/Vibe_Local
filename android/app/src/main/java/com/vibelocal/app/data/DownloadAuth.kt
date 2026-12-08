package com.vibelocal.app.data

import java.net.IDN
import java.net.URI

/**
 * Hugging Face download auth rules, ported from the reference
 * download extension (`extensions/download-extension/src/index.ts`, Wave D).
 *
 * The Rust oracle is `crates/vibe-local-download` (gated: diff 483/483,
 * exact). This is the native Kotlin reimplementation of its two pure
 * functions, against `DownloadController`. The reference's resume-plan
 * behaviour (saved file plan, resume rules) is NOT implemented here — see
 * the plan in `crates/vibe-local-download/src/lib.rs` ("Resume oracle");
 * this file covers only the auth-header rule, which is complete on its own.
 *
 * Behaviour, ported as-is (bugs included):
 * * [isHuggingFaceUrl] never throws: unparsable URLs answer `false`. The
 *   scheme is irrelevant — `ftp://huggingface.co/x` counts. Matching is
 *   against `URL.host`: hostname plus `:port` only when the port is
 *   non-default (`:443` on https is dropped), lowercased. Hosts:
 *   `huggingface.co`, `hf.co`, and any subdomain of either.
 * * [buildAuthHeaders] returns an empty map when the token is missing or
 *   blank or the batch is empty, attaches `Bearer <token>` only when
 *   *every* URL is a Hugging Face URL, and drops the token for mixed
 *   batches (never leak the token to a non-HF host) and for malformed URLs
 *   in the batch.
 * * The JS `TypeError` cases (non-array `items`, `null`/`undefined` item)
 *   are unrepresentable here: Kotlin's types make them impossible, so
 *   this API is total and never throws for them.
 *
 * WHATWG vs `java.net.URI` divergence, known and accepted: the reference
 * parses URLs with the WHATWG algorithm (UTS-46 IDNA); this uses
 * `java.net.URI` plus [IDN.toASCII] (IDNA 2003). They agree on every
 * recorded case (483/483, all ASCII). They can disagree on exotic
 * Unicode hosts (e.g. UTS-46 maps U+3002 IDEOGRAPHIC FULL STOP to `.`,
 * IDNA 2003 handling of some mappings differs) and on URLs `java.net.URI`
 * rejects but WHATWG accepts (e.g. a space in the path — WHATWG
 * percent-encodes it, `URI` throws). A host that only differs in those
 * exotic cases can never be a plain-ASCII `huggingface.co`, so the
 * mismatch direction is fail-closed (we refuse the token, never leak it).
 */
object DownloadAuth {

    /** Hosts that may receive the Hugging Face access token. */
    val HF_AUTH_HOSTS: List<String> = listOf("huggingface.co", "hf.co")

    /**
     * Whether [url] targets a Hugging Face host. Never throws.
     *
     * Mirrors `isHuggingFaceUrl` in `crates/vibe-local-download`.
     */
    fun isHuggingFaceUrl(url: String): Boolean {
        val host = urlHost(url) ?: return false
        return HF_AUTH_HOSTS.any { allowed -> host == allowed || host.endsWith(".$allowed") }
    }

    /**
     * The `Authorization` header for a batch of download URLs, or empty.
     * The token is attached only when every URL is a Hugging Face URL.
     *
     * Mirrors `buildAuthHeaders` in `crates/vibe-local-download`; the
     * `items` are reduced to their URLs because the header rule reads
     * nothing else from them. A `null` entry stands for an item whose
     * URL is absent or not a string, which is never a Hugging Face URL.
     * [DownloadController] calls this with a single-element list.
     */
    fun buildAuthHeaders(urls: List<String?>, hfToken: String?): Map<String, String> {
        if (hfToken.isNullOrEmpty() || urls.isEmpty()) return emptyMap()
        if (!urls.all { it != null && isHuggingFaceUrl(it) }) return emptyMap()
        return mapOf("Authorization" to "Bearer $hfToken")
    }

    /**
     * The `URL.host` of [url]: hostname plus `:port` when a non-default
     * port is present, lowercased; `null` when the URL does not parse.
     * Returns `null` for URLs without a host (relative, `mailto:`, …).
     */
    internal fun urlHost(url: String): String? {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return null
        }
        // JS `new URL` requires an absolute URL: a scheme-relative
        // `//huggingface.co/x` parses in `java.net.URI` but throws in JS.
        if (uri.scheme.isNullOrEmpty()) return null
        val rawHost = uri.host ?: return null
        if (rawHost.isEmpty()) return null
        val host = try {
            IDN.toASCII(rawHost, IDN.ALLOW_UNASSIGNED).lowercase()
        } catch (_: IllegalArgumentException) {
            return null
        }
        val port = uri.port
        if (port == -1) return host
        if (port == defaultPortForScheme(uri.scheme)) return host
        return "$host:$port"
    }

    private fun defaultPortForScheme(scheme: String?): Int = when (scheme?.lowercase()) {
        "http", "ws" -> 80
        "https", "wss" -> 443
        "ftp" -> 21
        else -> -1
    }
}
