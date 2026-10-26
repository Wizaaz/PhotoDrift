# PhotoDrift 0.5 设计说明

## 目标与布局

用于连续回顾、收藏和回收照片的原生 Android 工具。用户选择跟随系统的浅色与深色相册风格，主要试用机型为小米 17 Max 直板手机、澎湃 OS 4.0，以竖屏单手操作为主。主界面只有整理计数、照片、日期、相册与操作；没有权限横幅、标语、常驻教学或照片上的动作浮层。

竖屏使用只含计数和功能图标的工具栏、照片与信息组成的居中单元，以及底部固定操作条。照片保留原比例，20dp 圆角直接作用于图片。视口占满可用屏幕宽度，照片在屏幕边缘离开，不在横向内边距处被裁成直边。日期与相册跟随照片边界排布，横幅照片的文字不会被留在屏幕底部。

横屏采用照片与信息/操作区分栏，让竖图利用可用高度，避免日期因跟随窄图而被省略。界面尊重状态栏、导航栏和屏幕打孔区域；切换主题、方向或字号时保留整理位置。

## 配色与文字

有效色值定义在 `app/src/main/res/values/colors.xml` 与 `values-night/colors.xml`。

| 用途 | 浅色 | 深色 |
| --- | --- | --- |
| 画布 | `#F8FAFB` | `#101518` |
| 操作表面 | `#EAF0F2` | `#1E292F` |
| 菜单表面 | `#FFFFFF` | `#253239` |
| 主字 | `#182126` | `#E6EEF2` |
| 次字 | `#65737B` | `#9EADB5` |
| 收藏 | `#17584F` | `#9AD7CD` |
| 回收 | `#982F3B` | `#F0ADB0` |

采用系统 sans-serif：计数 14sp 中等字重、日期 14sp 常规字重、相册 12sp、操作 14sp。普通字号下日期与相册并置，大字号下纵向堆叠。尊重系统字体与字号，不捆绑额外字体。200% 字号时操作文字优先，必要时减少按钮内图形。

浅色次字与画布约 4.67:1。主界面底部四项操作为等距纯图标，不保留两块回收/收藏胶囊按钮。拖动时对应图标外圈随进度闭合，辅以轻微抬起、色彩与系统触感；静态状态没有多余轮廓。图标保留按钮语义、读屏描述、长按提示和至少 48dp 点击区域。深色单独配置文字和功能色，照片保持原色，禁用系统自动反色。常规触控区域至少 48dp，操作按钮高 52dp；菜单 20dp 圆角、48dp 行高。详情页保持黑色，仅有返回和打开相册图标。

启动图标按用户最终选择，完整恢复提交 `58039a4` 的第二版紫色叠放相片图案，包括自适应前景、背景与单色图层。导航、心形、回收和打开相册统一为 1.8dp 圆头线条；其余图标许可见 `third_party/`。

## 动效与触感

- 左下一张、右上一张、上收藏、下回收。横纵位移连续跟随原始触点，方向仅决定动作，不切换位置倍率；受限方向有 16% 位移阻力。
- 照片轻微旋转，上限 9°，缩小上限 2.5%。反馈由对应图标的颜色、最多 2dp 抬起与 6% 放大表达；圆环与点击区域保持稳定，按控件尺寸为描边留至少 3dp 内边距，照片内容不被动作标签遮挡。
- 完成阈值为卡片宽度的 24%，限制在 64–110dp；同方向快速甩动遵循 28dp 最小距离与 1100dp/s 速度条件。
- 阈值使用系统 GESTURE_THRESHOLD_ACTIVATE，退回到 74% 才撤销；释放时回收使用 CONFIRM，其余完成动作使用 GESTURE_END。遵循系统触感开关，应用不依赖震动作为唯一反馈。
- 退出位置依真实视口、缩放后的照片边界与旋转计算，145–230ms；剩余距离与手指释放速度参与时长，Bezier 首切线接续释放速度。下滑回收顺势收拢至 82%，最多轻转 3.5°，匹配的操作图标用阻尼比 0.62、刚度 750 的短弹簧回应。保持照片不透明；已经离开视口时直接结束视觉步骤。
- 取消使用 AndroidX SpringAnimation：stiffness 430、damping ratio 0.86，可在回弹途中重新接住。预览原位接替前层，不重复播放入场。
- 按钮按压缩小至 97%，90ms；松开 180ms 恢复，配合原生 ripple。照片信息在拖动时渐隐，交接后短暂恢复。
- 关闭系统动画时直接到最终状态，动作仍且仅执行一次。
- 拖动、退出与回弹时使用 `REQUESTED_FRAME_RATE_CATEGORY_HIGH`；空闲后恢复 `DEFAULT`，遵循系统和硬件的实际刷新率策略。一次手势内固定方向阻力，全部动作暂不可用时不开始拖动。

## 实现与验证

拖动期间不重排提示层、不重复绑定相同位图；层次通过 Z 属性控制。硬件绘制使用原生 outline，软件 Canvas 使用路径后备。删除大面积渐变遮罩并减轻投影，减少过绘。

收藏、浏览下一张和未授权回收的状态保存与退出动画并行；确认保存且退出结束后才应用结果。慢存储期间保持已显示的预览，失败恢复原图。系统回收继续使用官方 MediaStore 请求。图片从原图后台解码至实际视口的物理像素，保留原比例与方向，不依赖媒体提供者的低清缩略图质量。最大 600 万像素且受堆预算约束，复用原有按字节计量的 LRU 和双线程前后预加载；解码原图失败时才回退系统缩略图。冷图完成布局后才允许交互，不在手势中途替换当前位图。

`MotionChecks` 记录真实窗口触摸下的布局次数和整帧；原始结果与限制见 [性能记录](performance-0.4.md)。`capture_redesign.py` 检查主题、菜单、200% 字号、点击区域及横屏。模拟器验证不代表澎湃 OS 4.0 真机帧率或马达手感。

## 参考来源与适用范围

- [Google：布局与安全区域](https://developer.android.com/design/ui/mobile/guides/layout-and-content/layout-basics)
- [Google：卡顿诊断，重复布局、clipPath 与位图上传](https://developer.android.com/topic/performance/issues/render)
- [Google：View 自适应刷新率与交互提帧](https://developer.android.com/develop/ui/views/animations/adaptive-refresh-rate)
- [Google：触感设计与语义反馈](https://developer.android.com/develop/ui/views/haptics/haptics-principles)
- [Google：弹簧动画](https://developer.android.com/develop/ui/views/animations/spring-animation)
- [Google：双指缩放与拖动](https://developer.android.com/develop/ui/views/touch-and-input/gestures/scale)
- [Google：媒体管理与批量回收](https://developer.android.com/training/data-storage/shared/media)
- [小米：Android 16 手机应用适配指南](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=2035)。用于系统栏、自适应刷新率与触感能力核对；具体 API 依据对应 Android 官方文档。
- [小米：大屏应用 UX 设计指南](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=2041)。只借鉴内容完整、状态连续、避免过度拉伸的原则来修正辅助横屏布局，不作为用户直板机的主界面规范。
- [小米：MiHaptic 使用说明](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1526)。文档介绍参数与波形能力；本项目的简短阈值/确认反馈仍采用 Android 系统语义常量，由设备提供具体效果。
- [小米：深色模式设计文档](https://f3.market.xiaomi.com/download/MiPass/075b45ef4c2f46f92f87149b1150138793a417029/%E9%99%84%E4%BB%B61-%E5%B0%8F%E7%B1%B3%E6%B7%B1%E8%89%B2%E6%A8%A1%E5%BC%8F%E9%85%8D%E8%89%B2%E6%A0%87%E5%87%86%E8%AE%BE%E8%AE%A1%E6%96%87%E6%A1%A32.pdf)。这是较早的 MIUI 公开规范，借鉴对比度与独立暗色配色原则，不将旧版 SDK 接入方式当作当前 Android 实现。

本轮使用本地 frontend-design skill 进行方案、色板、实际截图与自我审查；采用自定义相册配色。

## 本轮参考与审视

参考 [Emil Kowalski Design Engineering skill](https://github.com/emilkowalski/skills/blob/main/skills/emil-design-eng/SKILL.md)、[Apple Designing Fluid Interfaces](https://developer.apple.com/videos/play/wwdc2018/803/) 与 [Apple Haptics](https://developer.apple.com/design/human-interface-guidelines/playing-haptics)。借鉴连贯、可中断、动量与同步确认的原则，以原生 Android 属性动画、弹簧和系统触感实现；不移植网页 CSS/React 代码，不叠加耗费绘制的模糊，也不增加会阻挡连续整理的长动画。

| Before | After | Why |
| --- | --- | --- |
| 顶部应用名和独立进度行 | 单行计数与工具图标 | 减少重复信息，让照片居中 |
| 四个相似的实心操作块 | 四枚等距纯图标与临时圆形进度环 | 操作主次明确 |
| 系统缩略图直接放大 | 按显示尺寸从原图解码并预加载 | 主页面保留照片细节 |
| 释放沿固定曲线平移 | 速度参与退出，下滑轻收拢，短促触感与图标回应 | 让确认动作清楚且保持连续 |
| 新 Logo | 恢复用户指定的第二版紫色叠放相片 | 遵循已确认的选择 |

0.5.1 修正操作栏 padding 裁切导致的圆环缺口，并增加很浅的同色渐变、低对比轨道与完整圆周绘制。像素回归覆盖真实操作栏四个方向的满进度轮廓，见 [0.5.1 精修记录](refinement-0.5.1.md)。
