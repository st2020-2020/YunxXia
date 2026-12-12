# :core:designsystem API reference (package `app.yunxia.core.designsystem`)
No dependency on :core:data / :core:oss — pass plain values in. All composables take `modifier` unless noted.

## Theme (`.theme`)
- `YunxiaTheme(darkTheme=false, dynamicColor=false, content)` — Gallery palette from [DESIGN_SPEC.md](DESIGN_SPEC.md), Inter with tabular figures and system fallback. Headline 31sp, title 21sp, body 16sp, metadata 14/13/12sp. Shapes 8/12/16/20/28dp. Optional dynamic colour on Android 12+.
- `YunxiaTheme.colors: YunxiaColors` — `mutedText, divider, warning(+Container/onWarningContainer), success(+Container/on), archiveContainer/onArchiveContainer, tileFolder/Doc/Text/Archive/Video Bg+Fg, avatars[6], avatarOn`.
- `YunxiaTheme.mono: TextStyle` / `YunxiaMono` — monospace 13sp for paths, keys, ETags.

## Chrome
- `AppChrome` / `LocalAppChrome` — `bottomBarHidden` flag screens set during multi-select.

## Icons (`.icon`)
- `YunxiaIcons.<Name>` (use with `Icon(…, tint)`): Bucket Transfer Settings Back Close Search More Folder FolderPlus FolderMove Image Video Audio Doc Pdf Code Archive File Upload Download Link Share Copy Trash Edit Check CheckCircle ChevronRight ChevronDown Sort Grid List Filter Camera Photo Shield Key Eye EyeOff Paste Info Warning Lock Fingerprint Wifi Pause Play Refresh Clock Globe Star Pin Qr ExternalLink UserPlus SelectAll Snowflake.
- `strokeIcon(name, vararg svgPaths, strokeWidth=1.8f)` / `fillIcon(name, vararg svgPaths)` — build new icons (no rect/circle; use path arcs).

## Components (`.component`)
- `class YxAction(label, onClick)` — action descriptor used below.
- `FileTypeTile(kind: FileTileKind, modifier, size=44.dp, cornerRadius=10.dp)` — a pale blue folder or a neutral tile for Image, Video, Audio, Pdf, Text, Archive and Other. The storage list uses 32dp icons.
- `GalleryTab(label, selected, onClick)` — a 16sp section label with a single short underline on the selected item.
- `StatusBadge(text, tone: BadgeTone = Neutral)`; `enum BadgeTone {Neutral, Warning, Archive, Success, Error}` — exceptions only.
- `SectionHeader(text, modifier, action: YxAction?)` — 48dp muted title with optional text button.
- `RegionHeader(text)` — primary 13sp 32dp group header.
- `YxSearchBar(placeholder, onClick, modifier, trailing: (@Composable () -> Unit)?)` — 56dp pill, tap-only.
- `Breadcrumbs(items: List<String>, onClick(index), modifier, onLongClick(index))` — scrolls to end; item 0 has bucket glyph; last highlighted.
- `ChoiceChipRow(options: List<String>, selected: Int, onSelect(Int), modifier, contentPadding)` — scrollable pill options with 48dp minimum height.
- `SegmentedChoice(options, selected, onSelect, modifier)` — 48dp minimum height. Measures labels and wraps options across rows when needed.
- `TransferProgressBar(fraction, modifier, color=primary)` — 4dp.
- `AvatarInitial(text, colorIndex, size=40.dp, modifier)` — neutral initial tile. The index is retained for compatibility.
- `SettingsRow(icon, title, onClick, modifier, subtitle?, value?)` — chevron row with a stacked value on narrow windows and at large font scales.
- `SwitchRow(icon, title, checked, onCheckedChange, modifier, subtitle?)` — whole row toggles (Role.Switch).
- `KeyValueRow(label, value, modifier, mono=false, onCopy: (() -> Unit)?)`.
- `SkeletonRow(modifier, count=1)` — shimmering placeholder rows.
- `EmptyState(icon, title, message, modifier, action: YxAction?)`.
- `ErrorPanel(title, message, modifier, icon=Lock, code?, requestId?, codeBlock?, primaryAction?, secondaryAction?)` — AccessDenied layout; policy card and request id are copyable.
- `InfoBanner(icon, text, modifier, tone=Warning, action: YxAction?)`.
- `ConfirmDialog(title, message, confirmText, onConfirm, onDismiss, icon?, dismissText="取消", destructive=false, confirmEnabled=true, content?)`.
- `rememberCopier(label="text"): (String) -> Unit` — copy to clipboard.

## Formatters (`.format`, pure Kotlin, unit-tested)
- `formatBytes(Long)` "4 KB" / "1.8 MB" / "248 MB" / "1.2 GB" (1024-based).
- `formatShortDate(epochMillis, now=currentTimeMillis, zone=systemDefault)` 今天 21:14 / 12-08 21:14 / 2025-12-31.
- `formatSpeed(bytesPerSecond)` "1.2 MB/s"; `formatEta(seconds)` 还剩 3 秒 / 还剩约 9 分钟 / 还剩约 2 小时 (/ 天).
- `formatCount(Long)` "12,904" below 50,000, then "8.4 万" / "210 万" / "1.2 亿".
- `regionDisplayName(regionId)` e.g. cn-hangzhou → 华东1（杭州）; unknown → id.
