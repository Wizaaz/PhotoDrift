# PhotoDrift 0.2

## 界面

相册整理的主角是照片。标题、收藏夹、待回收和菜单占一行；一条轻量进度位于照片上方。照片保持原比例。底部日期与相册居中，其后是同一基线的四个操作图标。

| 用途 | 颜色 |
| --- | --- |
| 画布 | `#121418` |
| 控件表面 | `#21252C` |
| 主文字 | `#EFF1F5` |
| 次文字 | `#A7ACB5` |
| 收藏与进度 | `#CDC6FF` |
| 回收 | `#F1B5AD` |

采用 Android 原生 sans-serif 字体和系统字号缩放：标题 24sp、照片信息 13sp、动作标签 12sp。顶部图标点击区域 48dp；底部次要/普通/主要动作分别为 48/64/72dp。按钮图形中心和标签基线保持一致。

界面不显示标语、权限教学或常驻手势说明。媒体管理授权入口放在“更多”菜单，系统设置负责展示权限信息。启动图标以叠放照片表达整理和流动，保留 Android 自适应图标的安全区域，并提供 monochrome 图层。

## 动效

- 拖动实时跟随原始触点坐标，旋转上限 11°，缩小上限 2.5%；方向标签随拖动距离渐显。
- 完成阈值为卡片宽度的 24%，限制在 64–110dp。距离超过 28dp 且同方向速度超过 1100dp/s 时也可完成，避免把快速轻点识别成删除。
- 越过完成阈值产生一次轻触反馈；退回阈值以内再越过可重新反馈。
- 完成手势沿相同方向飞出，220ms 加速曲线；下一张缩放与位移进入，320ms 轻微 overshoot。
- 未达阈值或收到 ACTION_CANCEL 时，360ms 回弹，不改变照片状态。多指输入取消本次手势。
- 按钮按下缩小至 93%，100ms；松开 180ms 恢复，并显示 ripple。
- 系统关闭动画时直接落到最终状态，仍且仅执行一次动作。
- 飞出、数据写入或系统回收请求期间锁定重复提交；图片准备好之后再显现新卡片。

## 开发依据

- [Google：移动端布局基础](https://developer.android.com/design/ui/mobile/guides/layout-and-content/layout-basics)
- [Google：Views 无障碍与至少 48dp 点击区域](https://developer.android.com/guide/topics/ui/accessibility/views/apps-views)
- [Google：View 位移动画](https://developer.android.com/develop/ui/views/animations/reposition-view)
- [Google：弹簧运动的交互语义](https://developer.android.com/develop/ui/views/animations/spring-animation)
- [Google：媒体管理权限与批量回收](https://developer.android.com/training/data-storage/shared/media)
- [Google Material Design Icons](https://github.com/google/material-design-icons)，Apache 2.0，许可见 `third_party/`。

SpringAnimation 文档用于交互设计参考；当前实现使用平台属性动画和 OvershootInterpolator，不引入额外的运行时动画库。
