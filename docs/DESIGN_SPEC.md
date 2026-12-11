# 云匣 Design Spec

The visual language and per-screen behaviour that the Compose implementation follows.
UI copy is Simplified Chinese; the spec itself is in English so it can be read next to the code.
The reusable building blocks are documented in [DESIGNSYSTEM.md](DESIGNSYSTEM.md).

## Visual design system
Light scheme (dark scheme: derive M3-consistent tonal equivalents):
- primary `#3451C7`, onPrimary `#FFFFFF`, primaryContainer `#DDE2FF`, onPrimaryContainer `#0B1A5E`
- secondaryContainer `#E1E2F3`, onSecondaryContainer `#1A1D2E`
- background/surface `#F8F9FD`, surfaceContainerLowest `#FFFFFF`, surfaceContainerLow `#F2F3F9`,
  surfaceContainer `#ECEDF4`, surfaceContainerHigh `#E6E7EF`, onSurface `#1A1C22`,
  onSurfaceVariant `#454852`, muted text `#5E616C`, outline `#757885`, outlineVariant `#C5C7D2`, divider `#E1E3EC`
- error `#B3261E`, errorContainer `#FFDAD6`, onErrorContainer `#410E0B`
- extended: warning container `#FFE1BF` / on `#5C3300` (public-read, metered network), success container
  `#C9F0DA` / on `#00391F` (tint `#1C6B4A`), archive container `#CDEBFA` / on `#003548`
- file-type tiles: folder `#DDE2FF`/`#3451C7`; pdf & docs `#FFDAD6`/`#B3261E`; code & text `#C9F0DA`/`#1C6B4A`;
  archive `#E1E2F3`/`#454852`; video dark tile `#2B2F3A` with white play glyph; images show the thumbnail.
- Type: system sans (Roboto + Noto Sans CJK on device); paths/keys/numbers in monospace.
  Title 22, body 16, secondary 14, caption 13, label 12.
- Shapes: chips 8dp, cards 16–20dp, list thumbnails 10dp, bottom sheets & dialogs 28dp, FAB 16dp, pills full.
- Icons: thin stroke icons (1.8 stroke on 24 grid), drawn as `ImageVector`s in `YunxiaIcons` — no
  material-icons-extended dependency.
- Badges only for exceptions: storage class badge only when not Standard (低频 / 归档 · 需解冻),
  ACL badge only for 公共读 / 公共读写.

## Screen specs
1. **Welcome**: app mark (bucket glyph on primary rounded square), headline 「把 OSS 装进口袋」, sub
   「像用手机文件夹一样，浏览、上传、预览和分享你的阿里云 OSS 文件。」, three feature rows with tonal
   icon tiles, green security note (RAM sub-account, keys encrypted on device, no own server) with link
   「怎么创建子账号」 (opens https://help.aliyun.com/zh/ram/user-guide/create-a-ram-user ), bottom buttons
   「添加阿里云账号」(filled) and 「我有 STS 临时凭证」(text).
2. **Add account**: top bar 「添加账号」 + 帮助; segmented AccessKey | STS 临时凭证; outlined fields:
   账号名称（可选）, AccessKey ID (mono, paste button), AccessKey Secret (password, eye + paste,
   helper 「本页禁止截屏；粘贴后会清空剪贴板」), Security Token (STS only, helper about expiry),
   地域 dropdown default 「自动检测（推荐）」 with helper; 高级选项 row (传输加速, 只访问指定 Bucket → bucket
   name + region inputs); connection result card (success: 「连接成功，找到 N 个 Bucket」 + chips 列出 Bucket ✓ /
   读取对象 ✓ / N 个地域 / 本机时间偏差 N 秒，已校准; failure: UiError). Bottom: 重新测试 (outlined) +
   保存并进入 (filled; enabled after a successful test). FLAG_SECURE on this screen.
3. **Buckets (home)**: pill search bar 「搜索 Bucket 或最近文件」 with account avatar (initial, colour by
   colorIndex) opening an account-switcher bottom sheet (accounts, ✓ current, STS expiry text, 添加账号,
   管理账号); 「常用位置」 horizontal cards (folder icon, label, bucket name) + 编辑; 「全部 Bucket N」 with sort
   button; region group headers (e.g. 华东1（杭州）) — map region ids to Chinese names; rows: tonal bucket
   tile, name, 「48.6 GB · 12,904 个文件」 when stat known, exception badges. Pull to refresh. Empty / error states.
4. **Browser (folder)**: top bar back + folder name + search + more; breadcrumb chips (bucket glyph + name,
   chevrons, current crumb highlighted primaryContainer; long-press → editable oss:// path field);
   filter chips 全部/图片/视频/文档 + sort + list/grid toggle; folders first (tile, name, chevron); file rows
   72dp (44dp thumb/tile, name ellipsized, 「1.8 MB · 12-08 21:14」, badges), trailing more button → detail
   sheet; in-progress uploads into this folder appear inline with progress + pause; extended FAB 「上传」
   (primaryContainer). Long-press → selection mode: top bar 「已选 N 项」+「共 X MB」, select-all; bottom action
   bar 下载 / 复制链接 / 移动到 / 删除 (error colour) / 更多; drag to extend selection. Grid mode: 3 columns,
   2dp gaps, date section headers 「12月8日 周一」, selected tile insets 10dp with rounded corners + check.
   Detail sheet: 64dp thumb, name, 「1.8 MB · JPEG · 2560 × 1440」; four round actions 预览 / 分享链接 (filled
   primary) / 下载 / 复制路径; chip row 重命名 / 移动到 / 复制到 / 删除; 属性 list: 路径 (mono, copy),
   访问权限 (inherited; public-read warning text), 公开地址 (public buckets, copy), 存储类型, 修改时间,
   类型, ETag, 元数据. Delete dialog: icon, 「永久删除 N 个对象？」, body with size and 「删除后无法恢复」,
   list of what is deleted; when > 100 objects require typing the number to enable 删除 (error filled).
   Downloads above the threshold / on metered network ask first with the size.
5. **Upload sheet**: handle; 「上传到」 + mono path + 更改; 4 source tiles 照片和视频 / 文件 / 拍照 / 新建文件夹
   (Photo Picker, OpenMultipleDocuments, TakePicture into cache FileProvider — no storage permission); divider;
   文件命名 chips 保留原名/时间戳/随机串 with live preview 「IMG_2041.heic → 20261210-143052.heic」;
   rows 同名文件 (自动加序号/覆盖/跳过), 存储类型, 上传前压缩图片 switch; 「上传完成后复制链接」 chips
   URL/Markdown/HTML/不复制; footnote about the system photo picker. Choices persist to settings.
6. **Share link**: top bar 分享链接 + file name; segmented 限时签名链接 | 公开地址 (public option only for
   public-read buckets) with hint; 有效期 chips 1 小时 / 1 天 / 7 天 / 自定义 (capped by
   `maxShareExpirySeconds()`); 格式 chips URL/Markdown/HTML; 域名 row; link box (mono, 4 lines max) + expiry
   line (clock icon, 「明天 14:30 过期」 / 「永久有效 · 任何人都能访问」 in warning colour); QR code (zxing) +
   「保存二维码图片」; bottom 分享到… (outlined, system share) + 复制链接 (filled).
7. **Preview**: dark (#0E0F12) full screen, gradient top bar with name + 「1 / 14 · 12月8日 21:14」 + info;
   image shown from the thumbnail-size processed URL first with pill 「预览图 412 KB」 + 「查看原图 1.8 MB」;
   pinch zoom; swipe between images in the folder; filmstrip; bottom actions 分享链接 / 下载 / 重命名 / 删除.
   Video/audio via Media3 with presigned URL; text (monospace, ≤512 KB); PDF downloaded to cache and rendered
   with PdfRenderer; other types → message + 下载.
8. **Transfers**: title 传输 + 全部暂停; tabs 进行中 N / 已完成 / 失败 N (error badge); metered-network banner
   (warning container) when big downloads wait for Wi-Fi; rows: direction circle (upload primary tonal,
   download neutral), name, mono 「→ bucket/prefix/」, progress bar, 「62% · 2.1 / 3.4 MB · 1.2 MB/s · 还剩 3 秒」
   (multipart: 「分片 74 / 320」), pause/resume; waiting rows 「等待 Wi-Fi」 + 立即下载; finished rows with
   复制链接 / 打开 / 查看; failed rows with reason + 重试 (retryable) or 查看原因 (shows UiError with
   suggested policy, copy button, 打开 RAM 控制台 https://ram.console.aliyun.com ).
9. **Error state (AccessDenied)**: lock icon in errorContainer circle, title 「没有写入这个目录的权限」, explanation
   naming the missing action, policy JSON card with 复制, request id (copyable), 重试 + 打开 RAM 控制台.
10. **Settings**: account card (avatar, 账号管理, 「2 个账号 · 当前：个人博客」); sections 安全 (指纹解锁 switch,
    离开后自动锁定 value), 传输 (大文件只在 Wi-Fi 下载 switch with 「超过 200 MB 时等待 Wi-Fi」, 同时传输,
    下载位置 「Download/云匣」), 流量与费用 (显示缩略图 switch 「通过 OSS 图片处理生成，每张约 10 KB 外网流量」,
    下载前提醒流量 500 MB), 分享 (默认有效期, 自定义域名), 外观 (主题 跟随系统/浅色/深色, 动态取色), 关于 (版本).
11. **Bottom navigation** (app): 存储 / 传输 (badge = running count) / 设置; shown on Buckets, Browser,
    Transfers, Settings.

## Copy
Say 文件夹 not 前缀, 链接 not 签名 URL. Explain errors as cause + next step; codes in small text.
Concrete numbers, not 「大量」. Sizes: 1.8 MB / 248 MB / 1.2 GB (1024-based, one decimal under 100).
Dates: today 「今天 21:14」, this year 「12-08 21:14」, older 「2025-12-31」.
