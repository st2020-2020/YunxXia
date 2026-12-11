# 架构说明

云匣是一个纯客户端应用：手机直接与阿里云 OSS 通信，没有自建服务器，也不收集任何数据。
本文说明模块划分、依赖方向、关键数据流和几个重要的设计取舍。

## 模块与依赖

```
                         :app
        ┌──────────┬──────┼───────┬──────────┬───────────┐
:feature:onboarding  browser  upload  preview  transfer  settings
        └──────────┴──────┬───────┴──────────┴───────────┘
                 :core:data  ──────►  :core:oss
                     │
           :core:designsystem（被 app 与所有 feature 使用，不依赖 data / oss）
```

| 模块 | 职责 |
|---|---|
| `:core:oss` | `OssGateway`：封装阿里云官方 `oss-android-sdk`，统一 Signature V4 签名、错误、预签名链接、分片上传与断点续传、时钟偏差校正 |
| `:core:data` | 仓库层（账号、Bucket、对象、传输、设置）、Room、DataStore、Keystore 加密、WorkManager 传输引擎、错误到界面文案的映射、依赖装配 `DataGraph` |
| `:core:designsystem` | 主题（浅色/深色/动态取色）、扩展色板、字体、`YunxiaIcons` 图标、通用组件、格式化工具 |
| `:feature:onboarding` | 欢迎页、添加/编辑账号 |
| `:feature:browser` | Bucket 列表、文件浏览、详情、多选操作、分享链接、目录选择器 |
| `:feature:upload` | 上传面板（相册、文件、拍照、新建文件夹、命名规则） |
| `:feature:preview` | 图片、视频、音频、文本、PDF 预览 |
| `:feature:transfer` | 传输列表（进行中 / 已完成 / 失败） |
| `:feature:settings` | 设置、账号管理 |
| `:app` | `Application`、`MainActivity`、导航与底部栏、应用锁、外部分享入口、运行时权限 |

依赖规则：

- feature 模块之间互不依赖，跨页面跳转由 `:app` 的导航层通过回调完成。
- feature 只依赖 `:core:data` 暴露的接口（`Repositories.kt`、`Models.kt`），不直接接触 `:core:oss`。
- `internal` 包里的实现不对外暴露，模块边界由 Kotlin 可见性保证。

## 依赖装配

不使用 Hilt/Dagger，而是一个手写的对象图 `DataGraph`：

- `DataGraphs.create(context)` 在 `YunxiaApp` 中创建唯一实例。
- Compose 界面通过 `LocalDataGraph.current` 取得依赖，再用 `viewModel { XViewModel(graph.objects, …) }` 创建 ViewModel。
- 预览和测试使用 `fake/FakeDataGraph`，界面在没有网络和账号时也能渲染。

## 界面层约定

- ViewModel 暴露 `StateFlow<UiState>`，界面是无状态的 Composable：只接收状态和回调，便于 `@Preview` 和测试。
- 仓库调用失败时抛出 `AppException(UiError)`。`UiError` 已经是给用户看的中文：原因、下一步、错误码，
  以及可选的“重试”或“复制权限策略”动作。

## 关键数据流

### 账号与密钥

1. 用户输入 AccessKey 或 STS 凭证后先“测试连接”：列出 Bucket、试读对象、检测地域并校准本机时间偏差。
2. 保存时，密钥由 `SecretVault` 使用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密，只有密文落盘。
3. `GatewayPool` 负责为账号创建和回收 `OssGateway`。当前账号的网关常驻；后台传输会“借用”网关，
   即使用户已切换到别的账号，传输仍能完成，没人使用后网关会被关闭。

### 浏览

- `ObjectRepository` 按“文件夹”（以 `/` 分隔的前缀）分页列出对象。
- `PageCache` 缓存各文件夹的第一页：内存 LRU 加磁盘 JSON，再次进入时先显示缓存，再后台刷新。
- 缩略图通过 OSS 图片处理参数生成的预签名链接加载（Coil，256 MB 磁盘缓存），不下载原图。

### 传输

```
界面 ──► TransferRepository ──► Room（任务表）──► WorkManager（每个任务一个唯一 Work）
                                                       │
                                            TransferWorker / TransferEngine
                                                       │ 前台服务 + 通知
                                                       ▼
                                                   OssGateway
```

- 每个上传、下载、复制、移动、删除任务都先写入 Room，再以唯一名称交给 WorkManager。
  进程被杀或手机重启后，任务会自动恢复。
- “大文件只在 Wi-Fi 下载”通过 WorkManager 的网络约束（`UNMETERED`）实现。
- 小于 5 MB 的文件直接上传；更大的文件走分片上传，并在应用私有目录保存断点记录，暂停或中断后可续传。
- 1 GB 以上的复制或移动使用 `UploadPartCopy` 分片复制，在服务端完成，不经过手机流量。
- 进度回调来自任意线程，由 `ProgressSink` 每秒最多采样两次后写库，避免刷爆数据库和界面。
- 下载先写到应用缓存，完成后经 `MediaStore` 发布到公共目录 `Download/云匣`。Android 10 以上无需存储权限。

### 签名与“SDK 不支持的部分”

官方 SDK 完成大多数请求。以下几项由模块内自研的 V4 签名器（`OssV4Signer`）配合 OkHttp 实现：

- 预签名分享链接（`OssPresigner`）
- `GetBucketStat`、`GetBucketLocation`
- 带 `x-oss-forbid-overwrite` 的 `CopyObject`，以及 `UploadPartCopy`

签名结果有单元测试，覆盖阿里云文档示例和与 SDK 签名结果的交叉验证（`OssV4SignerTest`、`SdkCrossCheckTest`）。

### 错误处理

- `:core:oss` 把 SDK 异常和 HTTP 错误统一为 `OssException(kind: OssErrorKind)`，并标注是否可重试。
- `:core:data` 中的 `ErrorMapper` 是生成用户可见错误的唯一入口。它会结合“当时在做什么”，
  例如在 AccessDenied 时生成缺少权限的 RAM 策略 JSON，方便用户一键复制去授权。
- 遇到 `RequestTimeTooSkewed` 时，网关会读取服务器时间、记录偏差并自动重试一次。

## 安全设计

- 不存在任何自建服务器，也没有统计或埋点。
- 密钥只以 Keystore 加密后的形式存储；日志中不输出密钥。
- `android:allowBackup="false"` 并配置了数据提取规则，密文不会进入云备份或设备迁移。
- 账号编辑页设置 `FLAG_SECURE`（禁止截屏和录屏），粘贴密钥后会清空剪贴板。
- 可选的应用锁使用 `BiometricPrompt`（强生物识别或设备凭据）。
- 推荐使用只授权必要 Bucket 的 RAM 子账号或 STS 临时凭证。

## 测试

单元测试运行在 JVM 上（`testDebugUnitTest`），覆盖：

- `:core:oss`：V4 签名、预签名、REST 操作解析、错误映射、时钟偏差、分片大小计算、与 SDK 的交叉校验
- `:core:data`：错误映射、命名与冲突策略、进度采样、格式化
- 各 feature：ViewModel 与纯逻辑（浏览、分享、账号表单、预览、设置、传输、上传）
