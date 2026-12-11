# Keyline Icons -> VectorDrawable conversion

Converter: `convert-keyline.py` (stdlib only, Python 3).

```sh
# From the Vibe_Local repo root; converts all 119 spec icons:
python3 android/tools/convert-keyline.py

# Convert a subset, or print the name mapping:
python3 android/tools/convert-keyline.py --only search settings gauge
python3 android/tools/convert-keyline.py --list
```

Source: Keyline Icons `icons/stroke/*.svg` (stroke, rounded, 2px, 24x24).
Output: `android/app/src/main/res/drawable/ic_keyline_<name>.xml`, dashes
become underscores (`message-square` -> `ic_keyline_message_square.xml`).

## What the converter guarantees

- `path d` is copied verbatim into `android:pathData`; every path is
  validated token by token (command set, argument counts) before writing.
- `circle`/`rect`/`line`/`polyline`/`polygon` are rewritten as equivalent
  path data (the current 120 icons use only `<path>`, but the mapping is
  implemented and tested by the same code path). Anything else is a hard
  error: the script never silently drops a subpath.
- Stroke is preserved: width 2, round caps, round joins. A source file
  outside that contract fails the run.
- 18 icons contain a filled dot path (`fill="currentColor"`,
  `stroke="none"`; the set's dot ladder). Those become `android:fillColor`
  paths; `fill-rule="evenodd"` becomes `android:fillType="evenOdd"`.

## Colour: `?android:attr/colorControlNormal`

Stroke and fill colour is the framework theme attribute, not a fixed
colour. Evidence, read from this repo's Kotlin tree: untinted `Icon(`
sites rely on the ImageVector overload's default tint
(`LocalContentColor.current`), but VectorDrawables go through the Painter
overload, whose default tint is `Color.Unspecified` (no tint applied), so
a fixed black would render black at every untinted site. The theme
attribute resolves per light/dark theme at inflation; an explicit
`tint = ...` at a call site still wins (Compose applies it as a
ColorFilter). The `android:`-prefixed form is deliberate: the app has no
AppCompat dependency, so AppCompat's `?attr/colorControlNormal` may not
exist at link time, while the framework attribute always does (verified:
`aapt2 link` against android-34 succeeds). Caveat: under the current
pre-rebuild theme (light framework parent, dark windowBackground) the
value resolves to the light-theme dark grey, so icons look dim until the
rebuilt light/dark theme ships; nav sites still need explicit tints for
selected/unselected states.

## Name mapping (parity spec section 4.1-4.9, deduped)

GAP resolutions, exactly as the spec directs:

| Spec need | Keyline name used |
|---|---|
| chat | `message-square` |
| edit | `pen` |
| trash / delete | `bin` |
| hub | `compass` |
| conversation tree | `folder-tree` (`list-nested` for nested lists) |
| contrast | `sun-moon` |
| memory / RAM | `gauge` (`cpu` for processor) |
| external link | `square-arrow-out-up-right` |
| leaderboard | `trophy` |
| expand | `maximize` |
| medal | `award` |
| speedometer | `gauge` |

Both members of the spec's "or" pairs are converted: `send` +
`send-horizontal`, `square` + `circle-stop`, `list-sort` +
`arrow-up-down`. Full list: `convert-keyline.py --list` (120 names).

## Verification

```sh
python3 android/tools/convert-keyline.py   # 120/120, exits non-zero on any failure
~/Android/Sdk/build-tools/34.0.0/aapt2 compile -o /tmp/vdout.zip \
    android/app/src/main/res/drawable/ic_keyline_*.xml
```

CI (`android-build`) is the link-time gate for the whole app; the
`?android:attr/` reference was additionally link-checked standalone
against android-34.

## Sizes (parity spec section 4.0)

24 dp default; 20 dp for dense list leading icons; 18 dp only for small
inline affordances. Never scale a 24-grid icon below 16 dp. Sizes are
recorded per usage by the UI wave, not here.
