# 拾光整理 / PhotoDrift

一个离线使用的安卓相册整理原型。每次显示一张随机排序的照片，利用碎片时间回顾、筛选和收藏。

## 操作

| 手势 | 整理模式 | 收藏模式 |
| --- | --- | --- |
| 上滑 | 收藏当前照片 | 保持收藏并浏览下一张 |
| 下滑 | 回收当前照片 | 回收当前照片 |
| 右滑 | 上一张 | 上一张收藏 |
| 左滑 | 下一张 | 下一张收藏 |

底部有同等功能的操作按钮。左右浏览保留已有的收藏状态；第一张右滑会回弹。通过右上角“更多 → 免确认回收”进入系统媒体管理设置，开启后下滑直接放入系统回收站，不再逐张确认。没有开启时，下滑加入本机的“待回收”队列，最后点“全部回收”才弹出一次系统批量确认。队列中点“撤回这张”可恢复原状态，上滑可改为收藏；取消批量确认会保留队列和原照片。超过 1000 张时分批处理。

收藏保存在应用数据库中，不会修改系统相册的“喜欢”标记；收藏照片撤回回收时会恢复收藏状态。

## 当前版本

- 查询有权访问的设备照片，首次随机排序；后续重开保持这轮顺序和整理状态，新照片自动加入。
- 显示拍摄日期与所属相册；支持独立查看、取消收藏。
- 点击当前照片打开全屏详情，支持双指缩放、双击放大/复原、拖动查看，以及通过图标打开外部相册。没有额外的操作说明文字；大图解码受内存预算限制。
- 支持“仅允许所选照片”。要整理完整相册，请授权“允许所有照片”。
- 照片原图不上传；界面加载的是系统提供的屏幕尺寸缩略图。应用只保存媒体 ID、顺序和处理状态。
- 适用 Android 16 / 17，最低 API 36，编译和目标 API 37。没有云同步、重复照片识别、视频支持或相册筛选。
- 卡片尺寸按照片比例贴合，圆角直接裁切照片；后层在拖动中显示真实的目标照片预览。邻近照片提前加载并受内存缓存上限约束。
- 四向手势包含跟手拖动、轻微旋转、统一的图标/动作标签、具有迟滞阈值的系统触感、飞出和弹簧回弹；系统关闭动画时动作仍会执行。

## 在 Android Studio 中运行

1. 用 Android Studio 打开本目录，安装 Android SDK Platform 37.0 与 Build Tools 36.0.0，让 Gradle 同步。
2. 连接 Android 16 / 17 手机，启用开发者选项和 USB 调试，运行 `app`；或者在已配置 SDK 的电脑上执行 `./gradlew assembleDebug`。
3. 首次启动点击“选择照片”。安装包在 `app/build/outputs/apk/debug/app-debug.apk`。

项目使用 Java、Android 原生 View、MediaStore、SQLite 和 Google AndroidX DynamicAnimation。首次构建需要下载 Gradle、Android 构建插件与依赖；应用运行时不需要联网。

### Windows 命令行构建

需要 JDK 17、Android SDK Platform 37.0 与 Build Tools 36.0.0。已有 Java 时可直接使用；使用 Scoop 安装的命令如下：

```powershell
scoop bucket add java
scoop install java/temurin17-jdk
```

Scoop 会设置用户 `JAVA_HOME` 并将 JDK 的 `bin` 加入 `PATH`。安装后重开终端，在项目根目录创建不提交到 Git 的 `local.properties`，设置 SDK 的实际路径，例如：

```properties
sdk.dir=C\:/Users/your-name/AppData/Local/Android/Sdk
```

然后执行：

```powershell
java -version
javac -version
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

项目使用 AGP 9.2.0 和 Gradle 9.4.1。单元测试覆盖方向判断、速度与距离阈值、误触和待回收的收藏状态恢复；静态检查报告位于 `app/build/reports/lint-results-debug.html`。

缩放几何另有 5 项本地测试。`ViewerTestRunner` 通过真实触摸注入验证双击、双指缩放、平移和页面重建恢复；设备测试 APK 由 `assembleDebugAndroidTest` 构建。

运行设备测试时传入 `-e suite swipe` 可执行 6 项手势连续性回归，覆盖斜向边界、受限方向、拖回中心、松手误触与重新接住卡片，并向实际主页面注入完整的拖出再返回路径。

传入 `-e suite navigation` 可检查一万条记录下的界面更新耗时、连续切图与控件复用。测量方法和限制见 [性能检查](docs/performance-0.3.1.md)。发布用 `assembleRelease` 生成关闭调试的 APK，目前沿用本机现有测试签名以支持覆盖安装；正式上架前需要独立管理签名密钥。

传入 `-e suite handoff` 可执行 10 项换图交接检查，包括延迟数据库写入、实际写入失败、快速重复操作、连续切换与冷图布局；确认已经可见的预览原位成为当前卡片，而非重新绑定并播放第二次入场。

`tools/verify_emulator.py` 使用本任务专用的 `PhotoDrift_API37` 模拟器与合成照片进行交互回归，输出截图、结果和动效录像至被 Git 忽略的 `qa-output/`。脚本需要 Pillow 与 `ANDROID_HOME`，会重置该模拟器中的测试应用数据。

`tools/capture_motion.py` 录制四向慢速拖动，供检查真实照片边缘、父容器裁切、后层预览和操作区遮挡层级。

## 设计方向

照片优先：统一的暮紫灰主题、淡紫色收藏动作、柔和珊瑚色回收动作。主界面保留照片、进度、日期与操作，不放标语、权限说明或手势教学文字。操作图标来自 Google Material Design Icons，触控区域至少 48dp；菜单为圆角浮层；滑出照片从操作区后方经过。启动图标为自绘的叠放相片，并提供主题单色版本。设计依据及动效参数见 [设计说明](docs/design.md)。

## 已知限制

- 整理进度保存在本机的应用数据里；卸载应用会清除应用内收藏和历史记录，但不会清除相册照片。
- 不同厂商的相册对系统回收站的展示、保留时长可能不同。
- 设备本地的媒体 ID 与整理数据库不参与云备份或跨设备迁移，以免在其他手机上对应到不同照片。
- Android 17 模拟器回归不能替代厂商真机验证；Android 16 仍需真机或独立系统镜像验证。
