# XenoBox 自身功耗优化

- Activity 停止后卸载壁纸视觉层，保留进程内 Coil 缓存，停止 GIF 和 Haze 采样。应用重新可见后恢复用户偏好。
- Android 10+ 可见时监听系统热状态。达到严重级别时暂停界面模糊，系统恢复后自动启用已保存的强度。读数为 Android 等级。
- 灵动胶囊仅在用户开启、权限可用、应用位于后台且屏幕亮起时渲染。前台或息屏时释放胶囊的 Binder 订阅，Android VPN 或本地代理继续由原有服务管理。前台服务通知按 Android 要求保留。
- 下载页面仅在可见且存在活动任务时轮询系统队列。刷新逻辑在后台不会停止 Android 系统下载任务。
- 设置 → 自身资源与功耗提供主进程的一次 CPU 时间与 PSS 样本。数据为主进程，后台 Go 核心需使用 Perfetto 或 adb 单独统计。无可靠唤醒数据时界面不显示该数值。

真机对比应使用相同 Android 版本、网络、屏幕亮度、温度及负载。建议采集锁屏、空闲、持续流量和 GIF/模糊组合场景。使用 Perfetto 测量自有进程和帧时间，使用 Android batterystats 比较相同 UID 的唤醒。当前没有真机功耗、发热或帧数测量结果。[Perfetto](https://perfetto.dev/docs/) · [Android Thermal API](https://developer.android.com/reference/android/os/PowerManager)
