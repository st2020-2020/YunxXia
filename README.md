<div align="center">

# 云匣 Yunxia

**把 OSS 装进口袋**

像用手机文件夹一样，浏览、上传、预览和分享你的阿里云 OSS 文件。

[![CI](https://github.com/st2020-2020/YunxXia/actions/workflows/ci.yml/badge.svg)](https://github.com/st2020-2020/YunxXia/actions/workflows/ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue)](LICENSE)

</div>

> [!NOTE]
> 当前为 **0.1.0-beta** 测试版：功能已完整实现并通过单元测试，但尚未在大量真机和真实账号上验证。
> 欢迎试用并[提交问题](https://github.com/st2020-2020/YunxXia/issues)。

## 为什么做云匣

阿里云官方没有面向个人的移动端文件管理 App，现有的第三方工具大多收费或界面陈旧。
云匣是一个开源、免费、没有自建服务器的原生 Android 客户端：你的密钥只保存在你自己的手机里，
所有请求都直接发给阿里云 OSS。

## 功能

**浏览与管理**
- 多账号切换，支持 AccessKey 与 STS 临时凭证；自动识别 Bucket 地域，自动校准手机时间偏差
- 按地域分组的 Bucket 列表，显示容量和文件数；常用位置一键直达
- 文件夹浏览：面包屑路径（长按可直接输入 `oss://` 路径）、类型筛选、排序、列表/网格切换、首屏缓存秒开
- 多选：批量下载、复制链接、移动、复制、删除（超过 100 个对象需要输入数量二次确认）
- 重命名、新建文件夹、查看属性（路径、访问权限、存储类型、ETag、元数据）

**上传与下载**
- 从相册、文件管理器、相机上传，或从其他 App“分享到云匣”
- 文件命名规则（保留原名 / 时间戳 / 随机串）、同名处理（自动加序号 / 覆盖 / 跳过）、上传前压缩图片
- 大文件分片上传与断点续传；后台运行，进程被杀或重启后自动恢复
- 下载保存到 `Download/云匣`；大文件可设置只在 Wi-Fi 下下载，下载前提示流量

**预览与分享**
- 图片（先看缩略图再按需加载原图，支持缩放和左右滑动）、视频、音频、文本、PDF
- 限时签名链接或公开地址，可选有效期，支持 URL / Markdown / HTML 格式、自定义域名和二维码
- 上传完成后自动复制链接

**安全**
- 密钥使用 Android Keystore（AES-256-GCM）加密保存，不进入云备份
- 可选的指纹或锁屏密码解锁，离开后自动上锁
- 权限不足时给出缺少的权限，并生成可一键复制的 RAM 授权策略
- 没有服务器、没有统计、没有广告

## 下载安装

从 [Releases](https://github.com/st2020-2020/YunxXia/releases) 下载最新的 `yunxia-*.apk`，在手机上打开安装。
需要 Android 8.0 及以上版本。

> [!IMPORTANT]
> 测试版使用开发者的调试证书签名。以后的正式版会换成正式证书，届时需要先卸载测试版再安装正式版。

## 快速开始：创建最小权限的 RAM 子账号

强烈建议**不要**使用主账号 AccessKey。请在 [RAM 控制台](https://ram.console.aliyun.com/users)
创建一个子账号，开启“使用永久 AccessKey 访问”，然后只授予它需要的权限。
下面是只能读写单个 Bucket `my-bucket` 的示例策略：

```json
{
  "Version": "1",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["oss:ListBuckets"],
      "Resource": ["acs:oss:*:*:*"]
    },
    {
      "Effect": "Allow",
      "Action": [
        "oss:GetBucketInfo",
        "oss:GetBucketLocation",
        "oss:GetBucketAcl",
        "oss:GetBucketStat",
        "oss:ListObjects",
        "oss:ListMultipartUploads"
      ],
      "Resource": ["acs:oss:*:*:my-bucket"]
    },
    {
      "Effect": "Allow",
      "Action": ["oss:GetObject", "oss:PutObject", "oss:DeleteObject", "oss:AbortMultipartUpload", "oss:ListParts"],
      "Resource": ["acs:oss:*:*:my-bucket/*"]
    }
  ]
}
```

只想浏览和下载时，去掉 `oss:PutObject`、`oss:DeleteObject` 等写操作即可。
App 遇到权限不足时，也会告诉你具体缺少哪一项权限。

## 从源码构建

需要 JDK 21 和 Android SDK（compileSdk 37.1）：

```bash
git clone https://github.com/st2020-2020/YunxXia.git
cd YunxXia
./gradlew :app:assembleDebug        # 调试包
./gradlew testDebugUnitTest         # 运行单元测试
```

国内网络可以加 `-Pyunxia.mirror=aliyun` 走阿里云 Maven 镜像。详见 [开发指南](docs/DEVELOPMENT.md)。

## 项目结构

```
app/                    应用入口、导航、应用锁、分享入口
core/oss/               OSS 访问层：官方 SDK 封装、V4 签名、预签名、错误归一
core/data/              数据层：仓库、Room、DataStore、密钥加密、后台传输引擎
core/designsystem/      主题、色板、图标与通用组件
feature/onboarding/     欢迎页、添加账号
feature/browser/        Bucket 列表、文件浏览、分享链接
feature/upload/         上传面板
feature/preview/        文件预览
feature/transfer/       传输列表
feature/settings/       设置、账号管理
docs/                   架构、开发、设计文档
```

## 文档

| 文档 | 内容 |
|---|---|
| [架构说明](docs/ARCHITECTURE.md) | 模块划分、数据流、传输引擎、签名与安全设计 |
| [开发指南](docs/DEVELOPMENT.md) | 环境搭建、构建命令、代码与文案约定 |
| [设计规范](docs/DESIGN_SPEC.md) | 视觉规范与各页面交互（英文） |
| [组件 API](docs/DESIGNSYSTEM.md) | `:core:designsystem` 组件参考（英文） |
| [更新日志](CHANGELOG.md) | 版本变更记录 |

## 已知限制

- 第一版只支持阿里云 OSS。
- 开启“传输加速”的账号，Bucket 级接口（容量统计、地域查询等）尚未经过实际验证。
- 传输列表中，“移动”任务目前显示为“复制”。
- 1 GB 以上文件的重命名在后台进行，但界面会立即提示“已重命名”。
- `release` 构建的混淆规则尚未经过真机验证，目前请使用 `beta` 构建。

## 路线图

- [ ] 真机与真实账号的端到端验证，修复已知限制
- [ ] 补齐 R8 混淆规则，发布正式签名版本
- [ ] 版本控制 Bucket 的历史版本浏览
- [ ] 归档 / 冷归档对象解冻
- [ ] 更多存储服务（S3 兼容、腾讯云 COS 等）

## 参与贡献

欢迎提交 Issue 和 Pull Request，请先阅读 [贡献指南](CONTRIBUTING.md)。
发现安全问题请按 [安全策略](SECURITY.md) 私下报告。

## 许可证

[Apache License 2.0](LICENSE) © 2026 st2020-2020

云匣是独立的开源项目，与阿里云官方无关。“阿里云”和“OSS”是其各自所有者的商标。
