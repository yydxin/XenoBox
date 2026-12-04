# XenoBox 0.2.6 双 Wi‑Fi 验证记录

## Android 公开接口

Android 12 起，设备可能支持互联网 Wi‑Fi 与仅本地 Wi‑Fi 并发。Android 13 起，设备还可能同时连接两个不受限、可提供互联网访问的 Wi‑Fi 网络。XenoBox 分别读取 `isStaConcurrencyForLocalOnlyConnectionsSupported()` 和 `isStaConcurrencyForMultiInternetSupported()`。系统报告支持多互联网并发时，XenoBox 也读取 `getStaConcurrencyForMultiInternetMode()`。这些值说明平台能力和系统当前模式，连接数量则以应用实际接收的物理网络为准。型号、ROM、芯片与系统配置都会影响结果。[AOSP STA/STA 并发](https://source.android.com/docs/core/connect/wifi-sta-sta-concurrency?hl=zh-cn) · [WifiManager](https://developer.android.com/reference/android/net/wifi/WifiManager)

应用通过 `registerNetworkCallback()` 被动观察系统对其公开的物理 Wi‑Fi 网络。Wi‑Fi 1 和 Wi‑Fi 2 对应此次观察中不同的 Android `Network`，仅有一条连接时继续保留已观察连接的卡片位置。受限网络、厂商私有链路或另一个应用专用的链路可能不会出现在回调中。某些设备只会在匹配频段的请求已经存在时呈现第二条链路。单一 `Network` 内的多频段链路（例如 Wi‑Fi 7 MLO）仍只占一张卡片。未出现第二条记录时，界面显示未观察到连接。需要旧版 `WifiManager.getConnectionInfo()` 才可能得到的信息保持未知，因为它只返回一条连接。[Android 网络状态](https://developer.android.com/develop/connectivity/network-ops/reading-network-state) · [WifiManager 并发模式](https://developer.android.com/reference/android/net/wifi/WifiManager#getStaConcurrencyForMultiInternetMode()) · [WifiInfo](https://developer.android.com/reference/android/net/wifi/WifiInfo)

卡片显示系统回调提供的信号和互联网验证结果。Android 12 起可通过 `NetworkCapabilities.transportInfo` 读取各网络的 `WifiInfo`。用户主动选择显示网络名称且授权前台精确位置权限后，XenoBox 使用 `FLAG_INCLUDE_LOCATION_INFO` 读取 Android 允许访问的 SSID。位置服务关闭、权限不足或系统清除该字段时，界面显示名称未知。SSID 仅用于当前界面，没有位置坐标查询、主动扫描和 SSID 存档。连接状态和系统允许的信号数据可独立显示。[NetworkCallback](https://developer.android.com/reference/android/net/ConnectivityManager.NetworkCallback) · [WifiInfo](https://developer.android.com/reference/android/net/wifi/WifiInfo)

## 厂商功能和网络用途

- 小米澎湃 OS 发布了 Android S/T 的双 Wi‑Fi 适配文档。面向第三方的路径依赖用户在系统页面建立辅助连接，再按频段使用应用自身的网络连接。文档指出直接操作 Wi‑Fi 的厂商系统 API 有严格权限检查。realme 用户手册将其双 Wi‑Fi 功能描述为网络加速功能，这类界面开关本身无法证明普通应用可以独立管理系统主辅网络。[小米双 Wi‑Fi 适配说明](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1653) · [realme 用户手册](https://r1.realme.net/general/20230130/1675070322576.pdf#page=13)
- 华为公开的 Wireless Kit 提供厂商专用的 SDK，可在已注册服务且符合设备及软件条件时控制和读取 Wi‑Fi 2。文档列出 Kirin 9000、EMUI 11.0 及以上与 HMS Core 5.3.0.300 及以上等要求。XenoBox 0.2.6 使用 Android 通用接口，华为接口及其实际授权、控制与状态范围仍需在目标设备上另行验证。[Wireless Kit 服务与支持矩阵](https://developer.huawei.com/consumer/en/doc/system-Guides/introduction-0000001050749815/) · [华为双 Wi‑Fi 接口](https://developer.huawei.com/consumer/en/doc/system-Guides/client-dev-dualwifi-preparations-0000001093141342/)
- 普通应用可在 Android 允许时为自己的套接字选择网络。开启 Android 多互联网功能的 setter 则要求特权。XenoBox 0.2.6 的用途选择器显示当前系统状态、用户选择、已保存配置和生效状态。主网络和辅助网络选项禁用，保存项保持为空，系统负责网络选择。[AOSP 多互联网并发](https://source.android.com/docs/core/connect/wifi-sta-sta-concurrency#concurrent-multiple-networks-with-internet-connection) · [Android 多网络 API](https://developer.android.com/reference/android/net/Network)
- VPN 属于应用可见的虚拟网络，可能在 capabilities 中同时体现物理承载方式。卡片只接受 `TRANSPORT_WIFI` 且有 `NET_CAPABILITY_NOT_VPN` 的非 VPN 网络。默认网络单独观察，只有系统明确报告 `TRANSPORT_VPN` 时才显示为 VPN。VPN 的 `setUnderlyingNetworks()` 描述已明确绑定的 VPN 上游，真正改变隧道出口还需要实际绑定、Android VPN 授权以及设备验证。本版本的用途选择器不提供 VPN 用途。[ConnectivityManager](https://developer.android.com/reference/android/net/ConnectivityManager#registerDefaultNetworkCallback(android.net.ConnectivityManager.NetworkCallback)) · [VpnService](https://developer.android.com/reference/android/net/VpnService#setUnderlyingNetworks(android.net.Network%5B%5D))

## 实机验证情况

开发环境未连接 Android 手机，也没有提供目标设备型号和 ROM。运行时界面查询当前设备的公开能力。现阶段实际双链路可见性、名称权限行为、状态变化及任何厂商专用控制均待实机验证。验证时记录设备型号、系统与厂商版本、系统并发模式、两张卡片状态和应用默认网络。

| 场景 | 预期结果 |
| --- | --- |
| 单 Wi‑Fi 或旧 Android | 一张卡片显示系统公开的信息，其余信息保持未知或未观察到。 |
| Android 13+ 开启系统多互联网且两条链路对应用可见 | 两张卡片分别显示对应连接。断开其中一条后，另一条保留原卡片位置。 |
| 拒绝精确位置权限或关闭系统位置服务 | 网络名称保持未知，连接和其他可公开数据独立更新。 |
| Wi‑Fi 加速的辅助链路对普通应用不可见 | 仅显示应用实际观察到的物理 Wi‑Fi。 |
| 已授权的 VPN 成为 XenoBox 默认网络 | 默认网络显示 VPN，物理 Wi‑Fi 卡片独立更新。查看用途不会改变连接状态。 |
| 切换到后台或退出智能应用管理 | 释放 Wi‑Fi 状态观察器，原有系统连接和 VPN 持续按既有配置运行。 |
