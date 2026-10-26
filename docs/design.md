# PhotoDrift 0.3

## 界面

相册整理的主角是照片。标题、收藏夹、待回收和菜单占一行；一条轻量进度位于照片上方。卡片边界贴合照片比例，24dp 圆角直接裁切照片；在图片、背景与变换后的整体上使用同一条裁切路径。后层是目标照片的真实缩略图，在拖动时渐显，静止时隐藏。底部日期与相册居中，其后是同一基线的四个操作图标。

| 用途 | 颜色 |
| --- | --- |
| 画布 | `#131217` |
| 控件表面 | `#211F27` |
| 浮层表面 | `#2B2833` |
| 主文字 | `#F5F0FA` |
| 次文字 | `#B4AFBD` |
| 收藏与进度 | `#CEC3F8` |
| 回收 | `#EEB9B0` |

采用 Android 原生 sans-serif 字体和系统字号缩放：标题 24sp、照片信息 13sp、动作标签 12sp。顶部图标点击区域 48dp；底部次要/普通/主要动作分别为 48/64/72dp。按钮图形中心和标签基线保持一致。

界面不显示标语、权限教学或常驻手势说明。媒体管理授权入口放在“更多”菜单，系统设置负责展示权限信息。启动图标以叠放照片表达整理和流动，保留 Android 自适应图标的安全区域，并提供 monochrome 图层。

菜单为 20dp 圆角浮层，48dp 行高、独立圆角 ripple 和短距离淡入淡出。主界面上方与下方的操作区维持固定层级，使用 16dp 渐隐边界，让移动卡片经过控件后方，避免照片与日期文字相互干扰。详情是纯黑全屏照片，仅保留返回和打开相册的图标。

## 动效

- 左滑下一张、右滑上一张、上滑收藏、下滑回收。回退到第一张时，使用阻尼回弹和“第一张”反馈，不飞出到同一张。
- 拖动在两个方向都连续跟随原始触点坐标；主方向仅决定动作，不切换位置倍率。不可执行方向单独使用 16% 位移阻力。旋转随横向位移连续变化，上限 9°，缩小上限 2.5%。拖回中心仍保持跟手，只有松手后才启动回弹；重新接住回弹卡片时保留当前姿态。反馈由统一的矢量图标与动作名组成。
- 完成阈值为卡片宽度的 24%，限制在 64–110dp。距离超过 28dp 且同方向速度超过 1100dp/s 时也可完成，避免把快速轻点识别成删除。
- 越过完成阈值使用系统 GESTURE_THRESHOLD_ACTIVATE；退回到阈值的 74% 才撤销激活，避免边界抖动反复震动。快速甩动和按钮操作使用轻量 GESTURE_END。遵循系统的触感开关，不自定义长时间波形。
- 完成手势沿相同方向飞出，230ms 加速曲线；下一张提前加载并在当前卡片下方露出，入场保持不透明，减少闪空。
- 取消使用 AndroidX SpringAnimation，stiffness 430、damping ratio 0.86，可直接抓住正在回弹的卡片。换图使用两个可交换的照片表面：后层预览原位提升为当前卡片，不重新绑定到旧卡片，也不重复播放入场弹簧。多指输入取消整理手势，详情页使用独立的 ScaleGestureDetector 实现缩放。
- 按钮按下缩小至 93%，100ms；松开 180ms 恢复，并显示 ripple。
- 系统关闭动画时直接落到最终状态，仍且仅执行一次动作。
- 飞出、数据写入或系统回收请求期间锁定重复提交；图片准备好之后再显现新卡片。
- 收藏、浏览下一张与未授权回收的状态保存，在确认手势后与飞出动画并行。确认保存成功且飞出结束后才应用整理结果；保存较慢时保持下一张预览，失败则恢复原图。冷图在布局完成后才提升为可交互卡片，后层不接收触摸。
- 缩略图缓存上限为 48MiB 或应用堆的 1/6，取较小值；详情解码上限为 1600 万像素或堆内存预算，先展示预览，再加载较高分辨率内容，并保留放大位置。

## 开发依据

- [Google：移动端布局基础](https://developer.android.com/design/ui/mobile/guides/layout-and-content/layout-basics)
- [Google：Views 无障碍与至少 48dp 点击区域](https://developer.android.com/guide/topics/ui/accessibility/views/apps-views)
- [Google：View 位移动画](https://developer.android.com/develop/ui/views/animations/reposition-view)
- [Google：弹簧运动的交互语义](https://developer.android.com/develop/ui/views/animations/spring-animation)
- [Google：触感设计原则](https://developer.android.com/develop/ui/views/haptics/haptics-principles)
- [Google：事件触感反馈](https://developer.android.com/develop/ui/views/haptics/haptic-feedback)
- [Google：双指缩放与拖动](https://developer.android.com/develop/ui/views/touch-and-input/gestures/scale)
- [Google：媒体管理权限与批量回收](https://developer.android.com/training/data-storage/shared/media)
- [Google Material Design Icons](https://github.com/google/material-design-icons)，Apache 2.0，许可见 `third_party/`。

主题采用自定义暮紫灰色板，参考 [theme-factory](https://github.com/anthropics/skills/tree/main/skills/theme-factory) 的色彩与字体一致性方法，具体交互仍采用 Android 的原生约定。
