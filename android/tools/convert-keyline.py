#!/usr/bin/env python3
"""Convert Keyline Icons stroke SVGs to Android VectorDrawables.

Usage (run from the Vibe_Local repo root):

    python3 android/tools/convert-keyline.py
    python3 android/tools/convert-keyline.py --only search settings gauge
    python3 android/tools/convert-keyline.py --list

Reads ``icons/stroke/<name>.svg`` from the Keyline Icons checkout and writes
``android/app/src/main/res/drawable/ic_keyline_<name>.xml`` (dashes become
underscores, e.g. ``message-square`` -> ``ic_keyline_message_square.xml``).

Source set: Keyline Icons, stroke style, rounded, 2px, 24x24 grid
(``viewBox="0 0 24 24"``, ``stroke="currentColor"``, ``stroke-width="2"``,
``stroke-linecap="round"``, ``stroke-linejoin="round"``, ``fill="none"``).
The script FAILS LOUDLY (non-zero exit, no partial output for that icon) on
anything outside that contract: a non-24 viewBox, a stroke width other than 2,
a cap/join other than round, an element it cannot convert, a path command it
cannot validate, or a fill/stroke combination it does not understand. It never
silently drops a subpath.

Element mapping (VectorDrawable has no circle/rect/line elements, so shapes
are rewritten as equivalent path data):
  path       -> android:pathData is the ``d`` attribute, verbatim
  circle     -> two-arc path
  rect       -> M/H/V path (rx/ry are rejected: rounded rects are not in the set)
  line       -> M ... L ...
  polyline   -> M ... L ...
  polygon    -> M ... L ... Z
  anything else (ellipse, text, g with a transform, ...) -> hard error

Colour decision (verified against the app's Compose Icon usage, not guessed):
  Every path gets ``android:strokeColor="?android:attr/colorControlNormal"``
  (stroked paths) or ``android:fillColor="?android:attr/colorControlNormal"``
  (filled paths, see below). Rationale, with evidence from this repo:
  - The current tree calls ``Icon(imageVector = Icons.Outlined.X, ...)``
    (e.g. MainScreen.kt bottom bar and drawer, ChatScreen.kt top bar).
    Most sites pass NO tint; they get their colour from the ImageVector
    overload's default tint, ``LocalContentColor.current``.
  - A VectorDrawable is used through the Painter overload,
    ``Icon(painter = painterResource(...))``, whose default tint is
    ``Color.Unspecified``: NO colour is applied and the drawable's own
    colour shows as-is. So a fixed colour (e.g. black) would render black
    at every untinted site, invisible on the dark theme, unless the UI
    wave adds an explicit tint at every single call site.
  - ``?android:attr/colorControlNormal`` is the theme's control colour:
    it resolves per light/dark theme at inflation, so untinted sites get a
    theme-correct colour with no call-site work. An explicit ``tint = ...``
    at a call site still wins, because Compose applies it as a ColorFilter
    that replaces the drawable's own colour; per-state colours (selected /
    unselected nav icons, accent tints) therefore keep working.
  - The ``android:``-prefixed form is deliberate: the app has no AppCompat
    dependency (build.gradle.kts: Compose BOM + material3 only), so the
    AppCompat ``?attr/colorControlNormal`` may not exist at link time,
    while the framework attribute always exists under the
    ``android:Theme.Material`` parent in themes.xml.
  Caveat, stated plainly: under the CURRENT pre-rebuild theme (light
  framework parent with a dark windowBackground override) the framework
  value resolves to the light-theme dark grey, so icons will look dim
  until the UI wave ships the rebuilt light/dark theme (parity spec
  section 7, fix 4.4). The UI wave must also pass explicit tints at nav
  sites for selected/unselected states: the attribute does not pick up
  NavigationBarItem's LocalContentColor.

Filled dots: 20 of the 121 icons contain a ``fill="currentColor"`` /
``stroke="none"`` path (the set's dot ladder: a sub-1px dot cannot be a
2px stroke, so small dots are drawn filled). Those paths become
``android:fillColor`` paths with no stroke attributes; ``fill-rule="evenodd"``
becomes ``android:fillType="evenOdd"``. This is a property of the source
drawings, not a converter choice.

Name mapping (parity spec section 4.1-4.9, deduped; GAP resolutions applied
exactly as the spec directs):
  chat            -> message-square      edit       -> pen
  trash/delete    -> bin                  hub        -> compass
  list-tree       -> folder-tree (+ list-nested for nested lists)
  contrast        -> sun-moon            memory     -> gauge (RAM/load), cpu (processor)
  external-link   -> square-arrow-out-up-right
  leaderboard     -> trophy              expand     -> maximize
  medal           -> award               speedometer -> gauge
  "or" alternatives named in the spec are converted as well, because the
  spec lists both as verified: send + send-horizontal, square + circle-stop,
  list-sort + arrow-up-down.
The full converted set is ICONS below (122 names: the 108-name spec set,
+ chevron-right added in Wave C Job 2 for settings navigation rows,
+ bluetooth + circuit-board added in Wave J for the System Monitor,
+ menu + volume-x added in the Wave M follow-up for the chat top bar,
+ arrow-up + camera + video added in the Voice round for the composer's
send button and the attachment panel — same Keyline stroke source, same
style lock — + more-horizontal added in the UI audit round (the drawable
existed and ChatScreen used it, but the name was never listed here, so
the inventory count was wrong), + reply added in the same round for the
swipe-to-reply arrow and the replied-to header, + palette added in the
Customization rename round (the paint-palette icon for Settings ->
Customization, replacing sun-moon there; sun-moon stays for the
Mode -> System row), + message-circle added in
the UI fix round for the Temporary chat button — house-drawn in the same
style lock from the Kimi reference (the Keyline set has no message-circle;
source lives in android/tools/keyline-source/, convert with --src).
The spec's inventory counts every name once; this script is the record of which names that is.
"""

from __future__ import annotations

import argparse
import os
import re
import sys
import xml.etree.ElementTree as ET

# ---------------------------------------------------------------------------
# Inventory: parity spec section 4.1-4.9, deduplicated. Sorted for stability.
# ---------------------------------------------------------------------------
ICONS = sorted(
    """
    activity arrow-down-to-line arrow-left arrow-right arrow-up arrow-up-down award
    badge-check battery-medium bin bluetooth bot bot-message brain camera chart-scatter check
    chevron-down chevron-right circle-check circle-dashed circle-plus circle-stop
    circuit-board clipboard-copy cloud-download code compass copy cpu download eye
    file-search file-text files filter folder folder-open folder-plus
    folder-tree gauge git-branch globe grid-2x2 hard-drive history image image-plus info
    key key-round keyboard list list-filter list-nested list-sort
    loader-circle maximize menu message message-circle message-sparkles message-square
    message-square-plus mic mic-off monitor moon more-horizontal more-vertical package
    palette panel-left paperclip pause pen pen-line pin play plug plug-zap plus
    puzzle refresh-cw reply rocket rotate-ccw router scan scan-search search send
    send-horizontal server server-off settings share shield shield-alert
    shield-check sliders-horizontal smartphone sparkles square
    square-arrow-out-up-right sun sun-moon terminal thermometer
    thermometer-sun triangle-alert trophy upload user-cog users video volume volume-x wifi wrench x
    zap
    """.split()
)

ATTR_COLOR = "?android:attr/colorControlNormal"
# Source SVGs are the Keyline 2px set (validated as-is); the OUTPUT
# stroke is thinner: 1.25 (2026-12-12, second weight round — user,
# again: lines still thick and heavy, make them thinner; the first
# round took 2 -> 1.5 and still read heavy). Measured from his Kimi
# references (920 px shots, ~2.34 px/dp): the hamburger lines are
# ~3.5 px alpha-weighted = ~1.5 dp rendered at a ~22 dp glyph, i.e.
# Kimi itself is NOT thinner than our 1.5 output was (1.375 dp
# rendered at 22 dp) — he wants thinner than Kimi, so 1.25 it is:
# 1.15 dp rendered at 22 dp, 0.99 dp at the drawer's 19 dp, still
# ~2.3 px on his 2.75-density phone at the smallest 16 dp icons.
SOURCE_STROKE_WIDTH = "2"
STROKE_WIDTH = "1.25"

# Path commands VectorDrawable understands, with their argument counts.
# (A is supported by VectorDrawable; this set happens to use only M/H/V/L/C/Z.)
_PATH_ARG_COUNTS = {
    "M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4,
    "Q": 4, "T": 2, "A": 7, "Z": 0,
}
_NUMBER_RE = re.compile(
    r"[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?"
)
_TOKEN_RE = re.compile(
    r"[A-Za-z]|[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?"
)


class ConvertError(Exception):
    """Raised for any source file that cannot be converted exactly."""


def _fmt_num(value: float) -> str:
    """Format a float the way the SVG wrote it: integers without a point."""
    if value == int(value):
        return str(int(value))
    text = repr(value)
    return text


def _parse_floats(text: str, what: str) -> list[float]:
    try:
        return [float(tok) for tok in text.replace(",", " ").split()]
    except ValueError as exc:
        raise ConvertError(f"non-numeric value in {what}: {text!r}") from exc


def _path_from_circle(el: ET.Element) -> str:
    cx = float(el.get("cx", "0"))
    cy = float(el.get("cy", "0"))
    r = float(el.get("r", "0"))
    if r <= 0:
        raise ConvertError(f"circle with non-positive r: {ET.tostring(el)!r}")
    return (
        f"M {_fmt_num(cx - r)},{_fmt_num(cy)} "
        f"a {_fmt_num(r)},{_fmt_num(r)} 0 1,0 {_fmt_num(2 * r)},0 "
        f"a {_fmt_num(r)},{_fmt_num(r)} 0 1,0 {_fmt_num(-2 * r)},0 Z"
    )


def _path_from_rect(el: ET.Element) -> str:
    rx = el.get("rx")
    ry = el.get("ry")
    if (rx not in (None, "0")) or (ry not in (None, "0")):
        raise ConvertError(f"rounded rect not supported: {ET.tostring(el)!r}")
    x = float(el.get("x", "0"))
    y = float(el.get("y", "0"))
    w = float(el.get("width", "0"))
    h = float(el.get("height", "0"))
    if w <= 0 or h <= 0:
        raise ConvertError(f"rect with non-positive size: {ET.tostring(el)!r}")
    return (
        f"M {_fmt_num(x)},{_fmt_num(y)} "
        f"H {_fmt_num(x + w)} V {_fmt_num(y + h)} H {_fmt_num(x)} Z"
    )


def _path_from_line(el: ET.Element) -> str:
    return (
        f"M {el.get('x1', '0')},{el.get('y1', '0')} "
        f"L {el.get('x2', '0')},{el.get('y2', '0')}"
    )


def _path_from_points(el: ET.Element, closed: bool) -> str:
    points = _parse_floats(el.get("points", ""), "points")
    if len(points) < 4 or len(points) % 2:
        raise ConvertError(f"bad points attribute: {ET.tostring(el)!r}")
    pairs = [f"{_fmt_num(points[i])},{_fmt_num(points[i + 1])}"
             for i in range(0, len(points), 2)]
    data = "M " + " L ".join(pairs)
    return data + " Z" if closed else data


def validate_path_data(data: str, icon: str) -> None:
    """Parse path data the way VectorDrawable would: fail on anything odd.

    Checks the command stream token by token: every command must be one
    VectorDrawable supports, every command must carry exactly its argument
    count (repeated argument groups allowed for M/L/H/V/C/S/Q/T/A), and
    nothing unparsed may remain. This is a structural check, not a render:
    aapt2 compile is the render-side gate (see README).
    """
    tokens = _TOKEN_RE.findall(data)
    if "".join(tokens).replace(" ", "") != data.replace(" ", "").replace(",", ""):
        raise ConvertError(f"{icon}: path data contains unparsable text: {data!r}")
    i = 0
    current: str | None = None
    first = True
    while i < len(tokens):
        tok = tokens[i]
        if tok.isalpha():
            if tok.upper() not in _PATH_ARG_COUNTS:
                raise ConvertError(f"{icon}: unsupported path command {tok!r} in {data!r}")
            current = tok.upper()
            if first and current != "M":
                raise ConvertError(f"{icon}: path data must start with M: {data!r}")
            first = False
            i += 1
            if current == "Z":
                current = None
                continue
        if current is None:
            raise ConvertError(f"{icon}: number without a command in {data!r}")
        need = _PATH_ARG_COUNTS[current]
        if i + need > len(tokens) or any(
            t.isalpha() for t in tokens[i:i + need]
        ):
            raise ConvertError(
                f"{icon}: command {current} lacks its {need} arguments in {data!r}"
            )
        for t in tokens[i:i + need]:
            if not _NUMBER_RE.fullmatch(t):
                raise ConvertError(f"{icon}: bad number {t!r} in {data!r}")
        i += need
        # After the first M pair, further pairs are implicit linetos.
        if current == "M":
            current = "L"


def _local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def convert_svg(svg_path: str, icon: str) -> str:
    """Convert one Keyline SVG to VectorDrawable XML text."""
    try:
        tree = ET.parse(svg_path)
    except ET.ParseError as exc:
        raise ConvertError(f"{icon}: not well-formed XML: {exc}") from exc
    root = tree.getroot()
    if _local(root.tag) != "svg":
        raise ConvertError(f"{icon}: root element is not <svg>")
    if root.get("viewBox") != "0 0 24 24":
        raise ConvertError(
            f"{icon}: unexpected viewBox {root.get('viewBox')!r} (want '0 0 24 24')"
        )

    # Root-level style lock, inherited by child paths unless overridden.
    # Defaults follow SVG semantics, not the style lock: an icon with no
    # strokes at all (more-vertical: one filled path, root carries no stroke
    # attributes) defaults stroke to "none", and width/cap/join are only
    # enforced where a stroke actually exists.
    def root_attr(name: str, default: str) -> str:
        value = root.get(name)
        return default if value is None else value

    root_stroke = root_attr("stroke", "none")
    root_width = root_attr("stroke-width", SOURCE_STROKE_WIDTH)
    root_cap = root_attr("stroke-linecap", "round")
    root_join = root_attr("stroke-linejoin", "round")
    root_fill = root_attr("fill", "none")
    if root_stroke == "currentColor":
        if root_width != SOURCE_STROKE_WIDTH:
            raise ConvertError(f"{icon}: stroke-width {root_width!r} (want source '2')")
        if root_cap != "round" or root_join != "round":
            raise ConvertError(
                f"{icon}: linecap {root_cap!r} / linejoin {root_join!r} (want round/round)"
            )
    elif root_stroke != "none":
        raise ConvertError(f"{icon}: root stroke {root_stroke!r} (want 'currentColor' or none)")

    path_xml: list[str] = []
    for child in root:
        tag = _local(child.tag)
        if tag == "path":
            data = child.get("d")
            if not data:
                raise ConvertError(f"{icon}: <path> without a d attribute")
        elif tag == "circle":
            data = _path_from_circle(child)
        elif tag == "rect":
            data = _path_from_rect(child)
        elif tag == "line":
            data = _path_from_line(child)
        elif tag == "polyline":
            data = _path_from_points(child, closed=False)
        elif tag == "polygon":
            data = _path_from_points(child, closed=True)
        else:
            raise ConvertError(
                f"{icon}: unconvertible element <{tag}>; refusing to drop it"
            )
        if child.get("transform") is not None:
            raise ConvertError(f"{icon}: transformed element not supported: <{tag}>")
        validate_path_data(data, icon)

        stroke = child.get("stroke", root_stroke)
        fill = child.get("fill", root_fill)
        fill_rule = child.get("fill-rule")
        if fill_rule not in (None, "nonzero", "evenodd"):
            raise ConvertError(f"{icon}: unsupported fill-rule {fill_rule!r}")

        if fill == "currentColor" and stroke == "none":
            # Filled dot (the set's dot ladder). No stroke attributes.
            attrs = [f'android:fillColor="{ATTR_COLOR}"']
            if fill_rule == "evenodd":
                attrs.append('android:fillType="evenOdd"')
            attrs.append(f'android:pathData="{_xml_escape(data)}"')
        elif fill == "none" and stroke == "currentColor":
            width = child.get("stroke-width", root_width)
            cap = child.get("stroke-linecap", root_cap)
            join = child.get("stroke-linejoin", root_join)
            if width != SOURCE_STROKE_WIDTH:
                raise ConvertError(f"{icon}: stroke-width {width!r} (want source '2')")
            if cap != "round" or join != "round":
                raise ConvertError(
                    f"{icon}: linecap {cap!r} / linejoin {join!r} (want round/round)"
                )
            attrs = [
                f'android:pathData="{_xml_escape(data)}"',
                f'android:strokeWidth="{STROKE_WIDTH}"',
                f'android:strokeColor="{ATTR_COLOR}"',
                'android:strokeLineCap="round"',
                'android:strokeLineJoin="round"',
            ]
            if fill_rule == "evenodd":
                # Harmless on a fill="none" path, but record it rather than drop it.
                attrs.append('android:fillType="evenOdd"')
        else:
            raise ConvertError(
                f"{icon}: unsupported fill/stroke combination "
                f"fill={fill!r} stroke={stroke!r}"
            )
        path_xml.append("    <path\n        " + "\n        ".join(attrs) + " />")

    if not path_xml:
        raise ConvertError(f"{icon}: no drawable elements found")

    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<!-- Keyline Icons, MIT (see THIRD_PARTY_NOTICES.md). '
        f'Converted from icons/stroke/{icon}.svg by android/tools/convert-keyline.py. -->\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp"\n'
        '    android:height="24dp"\n'
        '    android:viewportWidth="24"\n'
        '    android:viewportHeight="24">\n'
        + "\n".join(path_xml)
        + "\n</vector>\n"
    )
    # The output must itself be well-formed XML.
    try:
        ET.fromstring(xml)
    except ET.ParseError as exc:
        raise ConvertError(f"{icon}: generated XML is not well-formed: {exc}") from exc
    return xml


def _xml_escape(text: str) -> str:
    return (
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace('"', "&quot;")
    )


def drawable_name(icon: str) -> str:
    return f"ic_keyline_{icon.replace('-', '_')}.xml"


def repo_root() -> str:
    here = os.path.dirname(os.path.abspath(__file__))  # android/tools
    return os.path.dirname(os.path.dirname(here))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Convert Keyline Icons stroke SVGs to VectorDrawables."
    )
    parser.add_argument(
        "--src",
        default=os.path.expanduser(
            "~/workspace/.scratch/keyline-icons/icons/stroke"
        ),
        help="directory holding the Keyline icons/stroke/*.svg files",
    )
    parser.add_argument(
        "--out",
        default=os.path.join(repo_root(), "android", "app", "src", "main",
                             "res", "drawable"),
        help="output drawable directory",
    )
    parser.add_argument("--only", nargs="+", metavar="NAME",
                        help="convert only these Keyline names")
    parser.add_argument("--list", action="store_true",
                        help="print the Keyline name -> drawable mapping and exit")
    args = parser.parse_args(argv)

    if args.list:
        for name in ICONS:
            print(f"{name} -> {drawable_name(name)}")
        print(f"{len(ICONS)} icons")
        return 0

    wanted = args.only if args.only else ICONS
    unknown = sorted(set(wanted) - set(ICONS))
    if unknown:
        print(f"error: not in the spec inventory: {', '.join(unknown)}",
              file=sys.stderr)
        return 2

    missing = [n for n in wanted
               if not os.path.exists(os.path.join(args.src, f"{n}.svg"))]
    if missing:
        print(f"error: source SVG missing for: {', '.join(missing)}",
              file=sys.stderr)
        return 2

    os.makedirs(args.out, exist_ok=True)
    failures: list[str] = []
    for name in wanted:
        try:
            xml = convert_svg(os.path.join(args.src, f"{name}.svg"), name)
        except ConvertError as exc:
            failures.append(str(exc))
            continue
        with open(os.path.join(args.out, drawable_name(name)),
                  "w", encoding="utf-8") as fh:
            fh.write(xml)
    if failures:
        for failure in failures:
            print(f"error: {failure}", file=sys.stderr)
        print(f"converted {len(wanted) - len(failures)}/{len(wanted)}; "
              f"{len(failures)} failed", file=sys.stderr)
        return 1
    print(f"converted {len(wanted)}/{len(wanted)} icons -> {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
