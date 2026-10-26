# PhotoDrift 0.7.0 设计说明

## 内容空间与工具层

主要使用场景为小米 17 Max 直板手机、澎湃 OS 4.0，竖屏单手连续整理；Android 17，最低 Android 16。主界面只有整理计数、照片、日期/相册和必要操作，不出现应用名、权限横幅、标语或常驻教学。

照片保留自身比例和 20dp 圆角。中间区域负责计算静态照片的位置与大小，移动中的照片可以越过这个区域，直到真实屏幕安全边缘；操作区上沿不会再把照片裁成直边。顶部工具与底部托盘位于照片上层，只有控件自身的圆角表面覆盖经过其下方的照片。

横竖屏采用相同的居中照片舞台、顶部工具和底部悬浮托盘。移除固定的横屏右侧面板。日期与相册跟随静态照片成组排布；普通字号并置，大字号堆叠，狭长照片仍保留元信息的阅读宽度。

## 材质、文字与配色

| 用途 | 浅色 | 深色 |
| --- | --- | --- |
| 画布 | `#FAFAFA` | `#111111` |
| 主字 | `#202020` | `#EEEEEE` |
| 次字 | `#666666` | `#C6C6C6` |
| 蓝色强调（默认） | `#1764DB` | `#8EBBFF` |
| 薄荷强调 | `#12745D` | `#86DBBF` |
| 紫色强调 | `#7044CF` | `#C4ACFF` |
| 回收 | `#9B3A4A` | `#F1AFB7` |
| 浮层纯色 | `#FFFFFF` | `#000000` |

系统 sans-serif，计数 14sp 中等字重、日期 14sp、相册 12sp，其他操作文字 14sp。尊重系统字体与字号。主操作为纯图标，保留按钮语义、读屏描述、长按提示和至少 48dp 点击区域。

顶部工具和底部托盘采用纯白或纯黑底色与细轮廓，去掉蓝灰渐变。照片仍能经过工具下方，只被工具自身的圆角轮廓遮挡。共享高亮和弹性运动保留。

底部四项操作共享一个选择表面。方向改变时，选择表面沿托盘弹性移动，并根据距离轻微拉伸、平滑过渡颜色；取消时收回。替换孤立的进度圆圈与四块独立按钮。图标只轻抬和缩放，点击区域稳定。

文字操作按内容分配宽度，长标签优先完整显示；大字号允许换行并增加高度，移除文字按钮的独立胶囊背景。空收藏夹和空回收列表隐藏照片卡与无用操作区，保留顶部返回入口。

启动图标继续使用第二版紫色叠放相片（提交 `58039a4`），包含自适应前景、背景及单色版本。操作图标来源和许可见 `third_party/`。

## 动量与交接

- 上下一张、下上一张、左喜欢、右回收；跟手坐标与斜向拖回中心保持连续，受限方向使用 16% 阻力。同一手势内固定方向阻力，不因异步状态变化跳跃。
- 完成阈值为照片宽度的 24%，限制在 64–110dp；快速甩动遵循至少 28dp 距离与 1100dp/s 速度条件。
- 上下浏览从对应边缘揭示相邻照片；位置来自照片实际位移，不在超过动作阈值时突然把预览铺到正中。释放后前后照片沿纵轴退出与进入，同步衔接。
- 左右决定期间保持单张照片；释放后顺势退出对应侧边，喜欢缩至 90%、回收缩至 82%，下一张轻量显现。移除指向旧工具位置的收拢路径，避免更换手势后反向折返。
- 退出保留当前姿态，时长和 Bezier 首切线取决于距离与释放速度。退出 170–260ms。喜欢完成时入口图标以短弹簧回应。
- 取消继续使用 AndroidX 弹簧回到原位，可在回弹途中重新接住。托盘共享高亮使用刚度 520、阻尼比 0.82 的位置弹簧及刚度 560、阻尼比 0.88 的强度弹簧；目标可以连续重定向。
- 阈值触感使用系统 GESTURE_THRESHOLD_ACTIVATE/DEACTIVATE，并采用 74% 撤销迟滞；提交使用 GESTURE_END/CONFIRM。遵循系统触感与动画设置，不依靠触感作为唯一反馈。

存储与退出并行，确认写入成功且视觉退出结束后才应用结果。慢存储期间保留已显示预览，写入失败恢复原照片。已显示的后层仍原位成为当前视图，不重新绑定同一位图并重复入场。媒体回收遵循系统请求流程，不逐张增加权限提示。

## 总览与外观

收藏和待回收页面各有网格总览入口。总览只读索引本机已有记录，点击缩略图通过媒体 ID 回到原页面，不传递整份照片列表，也不在网格中误触执行回收。原页面保留撤回和取消收藏操作。已进入系统回收站的照片由系统相册管理。

总览采用虚拟化 GridView、方形 10dp 圆角缩略图、4dp 间距，列数随可用宽度调整。缩略图由两个后台任务加载、复用时取消旧请求，独立缓存上限 16MiB；不会把所有原图一次性解码。

外观设置提供系统/浅色/深色和三种强调色，纯色托盘、照片优先的布局保持一致。默认蓝色，喜欢和导航随强调色，回收始终保留红色。设置仅在本机保存。

## 系统喜欢

使用 [Android 16 MediaStore.markIsFavoriteStatus](https://developer.android.com/reference/android/provider/MediaStore#markIsFavoriteStatus(android.content.ContentResolver,%20java.util.Collection%3Candroid.net.Uri%3E,%20boolean))，左滑写入 IS_FAVORITE，取消收藏则取消系统标记。后台线程读回确认结果，和本地写入一起成功后才切换。异常时回滚本地事务，并在已尝试写系统标记时补偿恢复旧标记。两个存储不能组成跨进程原子事务，进程在两次提交之间被终止仍存在极窄的不一致窗口。

接口要求完整照片读取权限；不额外逐张申请确认。没有通过未公开的小米相册接口修改私有数据，不能保证系统标记一定出现在澎湃 4.0 相册的“喜欢”里，需要真机验证。不会在升级时批量覆盖历史收藏。

## 图片与性能

按实际视口的物理像素从原图后台解码，保留原始比例和解码方向。最大 600 万像素且受堆预算限制；沿用按字节计量的 LRU 与双线程前后预加载，仅原图读取失败时回退系统缩略图。

拖动使用变换与小范围自绘，不对每帧重新布局；硬件绘制使用 outline，软件 Canvas 才使用路径后备。交互、退出和回弹期间申请 HIGH 帧率档位，空闲恢复 DEFAULT，由系统决定实际刷新率。

`DockChecks` 验证真实主界面像素在原操作区边界之外仍能显示照片、水平决定保持单张、共享高亮不瞬移并具有弹簧运动。另保留手势、交接失败恢复、原图清晰度、详情缩放、完整整理流程和动态帧检查。模拟器结果不能替代小米 17 Max / 澎湃 OS 4.0 的真机帧率与马达体验。

## 参考与审视

参考并使用本地 frontend-design skill 与 [Emil Kowalski Design Engineering skill](https://github.com/emilkowalski/skills/blob/main/skills/emil-design-eng/SKILL.md)。方案与取舍见 [0.6 设计记录](redesign-0.6.md)。

| Before | After | Why |
| --- | --- | --- |
| 操作区上沿像黑色挡板裁切照片 | 照片经过悬浮工具下方，在真实安全边缘退出 | 让内容空间连续 |
| 不同比例的下一张居中叠放成横条 | 纵向页面揭示、横向单张决定与释放交接 | 避免突兀的尺寸交叠 |
| 孤立的图标与进度圈 | 统一托盘、可连续移动的共享高亮 | 让工具作为一层整体存在 |
| 横屏固定右侧面板 | 横竖屏共用居中舞台与悬浮工具 | 保持手机上的空间关系一致 |

- [Apple：Designing Fluid Interfaces](https://developer.apple.com/videos/play/wwdc2018/803/)
- [Apple：Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219/)
- [Apple：触感](https://developer.apple.com/design/human-interface-guidelines/playing-haptics)
- [Google：卡顿诊断、布局和绘制](https://developer.android.com/topic/performance/issues/render)
- [Google：View 自适应刷新率](https://developer.android.com/develop/ui/views/animations/adaptive-refresh-rate)
- [Google：弹簧动画](https://developer.android.com/develop/ui/views/animations/spring-animation)
- [Google：共享媒体](https://developer.android.com/training/data-storage/shared/media)
- [小米：Android 16 手机应用适配指南](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=2035)
- [小米：MiHaptic 使用说明](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1526)

借鉴 Apple 的内容/工具分层、动量与连续性，使用原生 Android 实现；平台文档中涉及 iOS 专用材料和 API 的部分不直接套用到 Android。
