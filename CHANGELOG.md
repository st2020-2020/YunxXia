# 更新日志

本项目的所有重要变更都会记录在这里。
格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

## [Unreleased]

## [0.1.1-beta] - 2026-12-11

### 优化与修复

- 添加账号测试连接遇到缺少 `oss:ListBuckets` 权限时，错误卡片直接提供「只访问指定 Bucket」一键切换入口，自动展开高级选项
- 「只访问指定 Bucket」的地域默认改为「自动检测（推荐）」，无需手动查找 Bucket 所在地域；同时增强自动检测兜底（无 `GetBucketLocation`/`GetBucketInfo` 权限时通过 `ListObjects` 探测）
- 修复手动指定错误地域时将 OSS 返回的地域不匹配 403 误判为「连接成功（无读取权限）」或缺少 RAM 权限的问题，改为明确提示实际所在地域
- CI 工作流补充构建 `beta` 安装包并支持推送 `v*` 标签自动发布 GitHub Release

## [0.1.0-beta] - 2026-12-11

首个测试版。

### 新增

- 账号：AccessKey / STS 凭证、连接测试、地域自动检测、时钟偏差校准、多账号切换、Keystore 加密保存
- 浏览：按地域分组的 Bucket 列表（容量与文件数）、常用位置、文件夹浏览、面包屑与路径直达、筛选、排序、列表/网格、首屏缓存
- 文件操作：多选、下载、复制链接、移动、复制（1 GB 以上走服务端分片复制）、重命名、新建文件夹、删除（大批量二次确认）
- 上传：相册、文件、拍照、外部分享入口；命名规则、同名策略、图片压缩、分片上传与断点续传
- 传输：WorkManager 后台传输与前台通知、暂停/继续/重试、仅 Wi-Fi 下载大文件、流量提醒
- 预览：图片（缩略图优先、缩放、滑动切换）、视频、音频、文本、PDF
- 分享：限时签名链接、公开地址、URL / Markdown / HTML 格式、自定义域名、二维码
- 设置：生物识别应用锁、主题与动态取色、传输与分享默认值
- 权限不足时给出缺少的 RAM 权限并生成授权策略

[Unreleased]: https://github.com/st2020-2020/YunxXia/compare/v0.1.1-beta...HEAD
[0.1.1-beta]: https://github.com/st2020-2020/YunxXia/compare/v0.1.0-beta...v0.1.1-beta
[0.1.0-beta]: https://github.com/st2020-2020/YunxXia/releases/tag/v0.1.0-beta
