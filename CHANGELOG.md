# 更新日志

本项目的所有重要变更都会记录在这里。
格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

## [Unreleased]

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

[Unreleased]: https://github.com/st2020-2020/YunxXia/compare/v0.1.0-beta...HEAD
[0.1.0-beta]: https://github.com/st2020-2020/YunxXia/releases/tag/v0.1.0-beta
