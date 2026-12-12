# Third-Party Notices

## Keyline Icons

The icons in `android/app/src/main/res/drawable/ic_keyline_*.xml` are
converted from Keyline Icons (stroke style, rounded, 2px, 24x24 grid),
`icons/stroke/*.svg`, by `android/tools/convert-keyline.py`. The conversion
rewrites the SVG into Android VectorDrawable XML: `path d` is copied verbatim
into `android:pathData`, and the output stroke width is 1.25 (the source
set is 2; thinned in two 2026-12-12 weight rounds, 2 -> 1.5 -> 1.25,
because the user found the lines too thick) with round caps/joins,
and the colour is the theme attribute `?android:attr/colorControlNormal`
(the source uses `stroke="currentColor"`). No converted icon artwork was
redrawn.

Two files are NOT converted. `ic_keyline_circle_ban.xml` is hand-drawn
by this project in Keyline style (24x24, stroke 1.25, round caps/joins):
a circle with a diagonal slash, the prohibited/ban mark used for Unload
in the model picker, because the Keyline stroke set has no ban icon.
It is our own drawing, not Keyline source material, so it is not
covered by the MIT notice below and is not in the converted list.
`ic_keyline_mic_wide.xml` is hand-drawn by
this project in Keyline style (24x24, stroke 1.25, round caps/joins) from
a reference image the user supplied, because the Keyline stroke mic
is visibly skinnier (6x12-unit capsule) than the reference (wider
capsule, shorter stem, thicker base). It is our own drawing, not
Keyline source material, so it is not covered by the MIT notice
below and is not in the converted list. The old converted
`ic_keyline_mic.xml` stays in the tree, unused, because the
converter regenerates it from the source set.

Keyline Icons is distributed under the MIT License, reproduced in full below:

```
MIT License

Copyright (c) 2026 Keyline Icons

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

### Converted icons (122)

- `activity`
- `arrow-down-to-line`
- `arrow-left`
- `arrow-right`
- `arrow-up`
- `arrow-up-down`
- `award`
- `badge-check`
- `battery-medium`
- `bin`
- `bluetooth`
- `bot`
- `bot-message`
- `brain`
- `camera`
- `chart-scatter`
- `check`
- `chevron-down`
- `chevron-right`
- `circle-check`
- `circle-dashed`
- `circle-plus`
- `circle-stop`
- `circuit-board`
- `clipboard-copy`
- `cloud-download`
- `code`
- `compass`
- `copy`
- `cpu`
- `download`
- `eye`
- `file-search`
- `file-text`
- `files`
- `filter`
- `folder`
- `folder-open`
- `folder-plus`
- `folder-tree`
- `gauge`
- `git-branch`
- `globe`
- `grid-2x2`
- `hard-drive`
- `history`
- `image`
- `image-plus`
- `info`
- `key`
- `key-round`
- `keyboard`
- `list`
- `list-filter`
- `list-nested`
- `list-sort`
- `loader-circle`
- `maximize`
- `menu`
- `message`
- `message-circle`
- `message-sparkles`
- `message-square`
- `message-square-plus`
- `mic`
- `mic-off`
- `monitor`
- `moon`
- `more-horizontal`
- `more-vertical`
- `package`
- `palette`
- `panel-left`
- `paperclip`
- `pause`
- `pen`
- `pen-line`
- `pin`
- `play`
- `plug`
- `plug-zap`
- `plus`
- `puzzle`
- `refresh-cw`
- `reply`
- `rocket`
- `rotate-ccw`
- `router`
- `scan`
- `scan-search`
- `search`
- `send`
- `send-horizontal`
- `server`
- `server-off`
- `settings`
- `share`
- `shield`
- `shield-alert`
- `shield-check`
- `sliders-horizontal`
- `smartphone`
- `sparkles`
- `square`
- `square-arrow-out-up-right`
- `sun`
- `sun-moon`
- `terminal`
- `thermometer`
- `thermometer-sun`
- `triangle-alert`
- `trophy`
- `upload`
- `user-cog`
- `users`
- `video`
- `volume`
- `volume-x`
- `wifi`
- `wrench`
- `x`
- `zap`

## Poppins

The body and display typefaces (`android/app/src/main/res/font/poppins_*.ttf`)
are the Poppins static fonts (`Poppins-<Weight>.ttf`, Thin 100 … Black 900),
downloaded from the google/fonts repository (`ofl/poppins`) on 2026-12-11. No
modification was made to the files.

Poppins is distributed under the SIL Open Font License, Version 1.1, reproduced
in full below:

```
Copyright 2020 The Poppins Project Authors (https://github.com/itfoundry/Poppins)

This Font Software is licensed under the SIL Open Font License, Version 1.1.
This license is copied below, and is also available with a FAQ at:
http://scripts.sil.org/OFL


-----------------------------------------------------------
SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007
-----------------------------------------------------------

PREAMBLE
The goals of the Open Font License (OFL) are to stimulate worldwide
development of collaborative font projects, to support the font creation
efforts of academic and linguistic communities, and to provide a free and
open framework in which fonts may be shared and improved in partnership
with others.

The OFL allows the licensed fonts to be used, studied, modified and
redistributed freely as long as they are not sold by themselves. The
fonts, including any derivative works, can be bundled, embedded,
redistributed and/or sold with any software provided that any reserved
names are not used by derivative works. The fonts and derivatives,
however, cannot be released under any other type of license. The
requirement for fonts to remain under this license does not apply
to any document created using the fonts or their derivatives.

DEFINITIONS
"Font Software" refers to the set of files released by the Copyright
Holder(s) under this license and clearly marked as such. This may
include source files, build scripts and documentation.

"Reserved Font Name" refers to any names specified as such after the
copyright statement(s).

"Original Version" refers to the collection of Font Software components as
distributed by the Copyright Holder(s).

"Modified Version" refers to any derivative made by adding to, deleting,
or substituting -- in part or in whole -- any of the components of the
Original Version, by changing formats or by porting the Font Software to a
new environment.

"Author" refers to any designer, engineer, programmer, technical
writer or other person who contributed to the Font Software.

PERMISSION & CONDITIONS
Permission is hereby granted, free of charge, to any person obtaining
a copy of the Font Software, to use, study, copy, merge, embed, modify,
redistribute, and sell modified and unmodified copies of the Font
Software, subject to the following conditions:

1) Neither the Font Software nor any of its individual components,
in Original or Modified Versions, may be sold by itself.

2) Original or Modified Versions of the Font Software may be bundled,
redistributed and/or sold with any software, provided that each copy
contains the above copyright notice and this license. These can be
included either as stand-alone text files, human-readable headers or
in the appropriate machine-readable metadata fields within text or
binary files as long as those fields can be easily viewed by the user.

3) No Modified Version of the Font Software may use the Reserved Font
Name(s) unless explicit written permission is granted by the corresponding
Copyright Holder. This restriction only applies to the primary font name as
presented to the users.

4) The name(s) of the Copyright Holder(s) or the Author(s) of the Font
Software shall not be used to promote, endorse or advertise any
Modified Version, except to acknowledge the contribution(s) of the
Copyright Holder(s) and the Author(s) or with their explicit written
permission.

5) The Font Software, modified or unmodified, in part or in whole,
must be distributed entirely under this license, and must not be
distributed under any other license. The requirement for fonts to
remain under this license does not apply to any document created
using the Font Software.

TERMINATION
This license becomes null and void if any of the above conditions are
not met.

DISCLAIMER
THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO ANY WARRANTIES OF
MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT
OF COPYRIGHT, PATENT, TRADEMARK, OR OTHER RIGHT. IN NO EVENT SHALL THE
COPYRIGHT HOLDER BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
INCLUDING ANY GENERAL, SPECIAL, INDIRECT, INCIDENTAL, OR CONSEQUENTIAL
DAMAGES, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
FROM, OUT OF OR IN CONNECTION WITH THE FONT SOFTWARE OR THE USE OR
OTHER DEALINGS IN THE FONT SOFTWARE.
```

## Maker brand icons (model list / chat pill)

Small brand marks shown next to model names purely to identify each
model's maker (nominative use). Each mark is the trademark of its
owner; no endorsement is implied. Fetched 2026-12-12:

- Qwen, Meta, Mistral AI, DeepSeek, NVIDIA, Hugging Face — vector
  paths from Simple Icons (https://simpleicons.org, CC0 1.0 icon
  set; the underlying marks remain their owners' trademarks),
  converted to Android vector drawables (`ic_maker_*.xml`).
- Liquid AI, Prism ML, Microsoft, IBM — the makers' own official
  organisation avatars from Hugging Face
  (huggingface.co/LiquidAI, /prism-ml, /microsoft, /ibm-granite),
  resized to 96 px PNG (`ic_maker_*.png`). Microsoft and IBM are
  not in Simple Icons (brand-policy removal), hence the avatars.
- Google — Google's official multicolour "G" from Google's own
  branding CDN (gstatic.com, googleg_standard_color_128dp),
  resized to 96 px PNG.

## bitnet.cpp (microsoft/BitNet)

The bitnet.cpp sidecar server (`libbitnet_server.so`, built by the
`bitnet-server-android` CI job) is built from microsoft/BitNet at
commit `0b341e582afbf9e1011f24744b554c96a3477eb5`, including its
`3rdparty/llama.cpp` submodule (isHuangXin/llama.cpp fork at
`390c307752ab78fd8189f359d6954c9ba1be74af`). BitNet is distributed
under the MIT License:

```
MIT License

Copyright (c) Microsoft Corporation.

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Visual-effects inspirations (liquid-metal ring, generative loaders, voice waveform)

Added 2026-12-12. These are pattern inspirations recreated
natively in Jetpack Compose; no web code was copied into this
project.

- **metal-fx** (https://metal.jakubantalik.com) — the animated
  liquid-metal ring around buttons/chips (silver preset) inspired
  `ui/common/LiquidMetal.kt`. metal-fx is distributed under the
  MIT License. Our implementation is original: the AGSL shader
  (angular silver flow through this app's SILVER palette), the
  static-gradient fallback, and the Compose wiring were written
  for Vibe Local and do not reproduce metal-fx source code. In
  particular the shader is not a port of Paper Shaders'
  `liquidMetal` shader (Apache-2.0) — it was written from
  scratch for a thin ring, so no Paper Shaders code or shader
  approach is used.
- **generativeloaders.com** — the React text-loader patterns
  (Decode, Skeleton, Cascade, among others) inspired
  `ui/common/GenerativeLoaders.kt`: a Decode scramble-resolve
  thinking label, Skeleton lines while waiting for a reply, and
  a Cascade block reveal when the finished reply lands. Pattern
  recreation only; no code copied.
- **Voice waveform** (`ui/common/VoiceWaveform.kt`) is original:
  thin silver bars driven by the system speech recogniser's real
  microphone level (`SpeechRecognizer.onRmsChanged`). No
  third-party waveform code or assets.

## Design-system effect patterns (uiverse.io)

Added 2026-12-12. The approved Figma design system adapts
interaction patterns from uiverse.io elements into this app's own
language (silver default, thin lines, Poppins Light, theme accent).
These are pattern recreations written natively in Jetpack Compose
(`ui/common/DesignEffects.kt`, picker disc in
`ui/chat/ModelPalPickerSheet.kt`); no uiverse code (HTML/CSS/JS)
was copied into this project, and our own signs are kept where the
app already has them (Load up-arrow, Unload ban mark — never an X).

- **unlucky-sheep-74** — neumorphic inset switch → `VibeSwitch`.
- **gentle-cheetah-21** — blurred gradient blob inside a pill
  button → `VibePrimaryButton`.
- **thin-hound-49** — hand-drawn scribble checkbox that overshoots
  the box → `VibeCheckbox`.
- **jolly-robin-0** — neumorphic disc that sinks when pressed →
  the picker Load/Unload disc.
- **young-walrus-64** — lava-orb send disc while thinking →
  `LavaOrbStopDisc` (silver blobs, white stop square).
- **quiet-bulldog-16** — floating Zzz wake state → `WakeZzz`,
  with shake-to-reload and a tap path.
- **red-duck-82** — rising starfield particles → the empty-home
  silver particles (`RisingParticles`), only before chat starts.
