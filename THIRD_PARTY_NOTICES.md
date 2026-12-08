# Third-Party Notices

## Keyline Icons

The icons in `android/app/src/main/res/drawable/ic_keyline_*.xml` are
converted from Keyline Icons (stroke style, rounded, 2px, 24x24 grid),
`icons/stroke/*.svg`, by `android/tools/convert-keyline.py`. The conversion
rewrites the SVG into Android VectorDrawable XML: `path d` is copied verbatim
into `android:pathData`, stroke width 2 with round caps/joins is preserved,
and the colour is the theme attribute `?android:attr/colorControlNormal`
(the source uses `stroke="currentColor"`). No icon artwork was redrawn.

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

### Converted icons (108)

- `activity`
- `arrow-down-to-line`
- `arrow-left`
- `arrow-right`
- `arrow-up-down`
- `award`
- `badge-check`
- `battery-medium`
- `bin`
- `bot`
- `bot-message`
- `brain`
- `chart-scatter`
- `check`
- `chevron-down`
- `circle-check`
- `circle-dashed`
- `circle-plus`
- `circle-stop`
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
- `message`
- `message-sparkles`
- `message-square`
- `message-square-plus`
- `mic`
- `mic-off`
- `monitor`
- `moon`
- `more-vertical`
- `package`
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
- `wifi`
- `wrench`
- `x`
- `zap`
