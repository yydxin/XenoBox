# 连续动画系统

Navigation Compose 保有四个顶层入口及现有返回栈。工具卡片与设置行提供基于目标路由的共享边界，AndroidX SharedTransitionLayout 在打开与返回时匹配容器并插值位置、尺寸与裁切。相同入口未参加当前转场时，Navigation Compose 使用现有位移与透明度回退。应用无定时器等待转场结束，导航和业务操作仍直接响应。

顶部两个胶囊和导航选中底色使用 Material 3 Expressive MotionScheme 的空间动画。导航高度与标签区域共同变化，底部外轮廓和正圆连接按钮继续使用圆形形状。配置列表沿用稳定节点 ID 及现有列表动效。Compose 和 Navigation 的动画遵循系统时长缩放。

参考 [共享元素](https://developer.android.com/develop/ui/compose/animation/shared-elements)、[Androidify](https://github.com/android/androidify) 和 [Now in Android](https://github.com/android/nowinandroid)。手机与宽屏的共享边界和预测性返回仍需要设备验收。
