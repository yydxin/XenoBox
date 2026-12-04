# HDify 下载模块核查

已核对 `YuEx-DEV/HDify`，维护者账号为 `YuEx-DEV`。审查基于提交 `c479159ab053cfc82fcc39b6260766f4e41bd3b9`。该提交的 README 和 Android 下载源码证实这是包含媒体下载功能的 HDify 项目。[仓库及源码](https://github.com/YuEx-DEV/HDify/tree/c479159ab053cfc82fcc39b6260766f4e41bd3b9)

GitHub 许可证接口没有识别到仓库许可证。提交根目录也没有 LICENSE、COPYING 或 NOTICE。随 Windows 工具附带的模型许可证仅覆盖相应组件。下载模块复制与改编须等权利人提供 GPL 兼容授权。以下 XenoBox 直链功能由 XenoBox 独立实现。[原项目下载模块](https://github.com/YuEx-DEV/HDify/tree/c479159ab053cfc82fcc39b6260766f4e41bd3b9/app/src/main/java/com/example/hdify/data/downloader)

| 核查范围 | HDify 源码证据 | XenoBox 0.2.1 |
| --- | --- | --- |
| 平台链接解析 | `MediaDownloaderRepository` 调用 TikWm、Instagram、YouTube、Twitter 和 SoundCloud 提取器 | HDify 迁移因许可阻塞。独立实现由用户主动解析的 HTTPS 媒体文件直链 |
| 视频、音频、图片 | 提取器和 `ExtractedMediaInfo`、`MediaDownloadOption` 提供各平台媒体选项 | 使用服务器响应的媒体 MIME；图片提供预览；单文件由 Android 下载 |
| 格式及清晰度 | `DownloadFormat`、`MediaDownloadOption`、原下载页面选项 | 显示真实直链 MIME 和可用大小，文件名可编辑。多清晰度须由源链接提供 |
| 进度 | `DownloadProgress` 与原下载 ViewModel | 读取 Android 下载管理器的已传输字节、总量和状态。本次会话根据两次采样计算速度 |
| 队列、历史、后台和失败 | 原下载仓储、ViewModel 及下载页面 | 使用系统下载队列；保存系统任务 ID；显示完成和失败。取消或手工重新解析原连接 |
| 系统分享、保存文件 | 原项目分享入口和移动端下载界面 | 接收系统纯文本分享；任务由用户确认；完成文件可用系统文档选择器另存 |
| 图集、批量下载、手动暂停继续、媒体库自动归档 | 未将这些能力认定为各平台均已实现 | 本次独立直链入口未实现这些操作 |

网络下载无需提交第三方 API 密钥。遇到需要登录、平台限权、付费或 DRM 的链接，使用该内容服务授权的下载方式。
