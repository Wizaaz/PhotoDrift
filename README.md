# 拾光整理 / PhotoDrift

一个离线使用的安卓相册整理原型。每次显示一张随机排序的照片，利用碎片时间回顾、筛选和收藏。

## 操作

| 手势 | 整理模式 | 收藏模式 |
| --- | --- | --- |
| 上滑 | 跳过当前照片，保留原文件 | 返回整理 |
| 下滑 | 回收当前照片 | 回收当前照片 |
| 右滑 | 加入应用内收藏 | 下一张收藏 |
| 左滑 | 回看上一张 | 上一张收藏 |

底部有同等功能的操作按钮。通过右上角“更多 → 免确认回收”进入系统媒体管理设置，开启后下滑直接放入系统回收站，不再逐张确认。没有开启时，下滑加入本机的“待回收”队列，最后点“全部回收”才弹出一次系统批量确认。队列中上滑或点“撤回这张”可恢复；取消批量确认会保留队列和原照片。超过 1000 张时分批处理。

收藏保存在应用数据库中，不会修改系统相册的“喜欢”标记；收藏照片撤回回收时会恢复收藏状态。

## 当前版本

- 查询有权访问的设备照片，首次随机排序；后续重开保持这轮顺序和整理状态，新照片自动加入。
- 显示拍摄日期与所属相册；支持独立查看、取消收藏。
- 支持“仅允许所选照片”。要整理完整相册，请授权“允许所有照片”。
- 照片原图不上传；界面加载的是系统提供的屏幕尺寸缩略图。应用只保存媒体 ID、顺序和处理状态。
- 适用 Android 16 / 17，最低 API 36，编译和目标 API 37。没有云同步、重复照片识别、视频支持或相册筛选。
- 四向手势包含跟手拖动、旋转、方向标签、阈值触感、飞出和回弹；系统关闭动画时动作仍会执行。

## 在 Android Studio 中运行

1. 用 Android Studio 打开本目录，安装 Android SDK Platform 37.0 与 Build Tools 36.0.0，让 Gradle 同步。
2. 连接 Android 16 / 17 手机，启用开发者选项和 USB 调试，运行 `app`；或者在已配置 SDK 的电脑上执行 `./gradlew assembleDebug`。
3. 首次启动点击“选择照片”。安装包在 `app/build/outputs/apk/debug/app-debug.apk`。

项目使用 Java、Android 原生 View、MediaStore 和 SQLite，不依赖第三方运行时库。需要联网下载的只有首次构建时的 Gradle 与 Android 构建插件；应用运行时不需要联网。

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

`tools/verify_emulator.py` 使用本任务专用的 `PhotoDrift_API37` 模拟器与合成照片进行交互回归，输出截图、结果和动效录像至被 Git 忽略的 `qa-output/`。脚本需要 Pillow 与 `ANDROID_HOME`，会重置该模拟器中的测试应用数据。

## 设计方向

照片优先：深色中性画布、淡紫色收藏动作、低饱和珊瑚色回收动作。主界面保留照片、进度、日期与操作，不放标语、权限说明或手势教学文字。操作图标来自 Google Material Design Icons，触控区域至少 48dp；窗口避让系统栏。启动图标为自绘的叠放相片，并提供主题单色版本。设计依据及动效参数见 [设计说明](docs/design.md)。

## 已知限制

- 整理进度保存在本机的应用数据里；卸载应用会清除应用内收藏和历史记录，但不会清除相册照片。
- 不同厂商的相册对系统回收站的展示、保留时长可能不同。
- 设备本地的媒体 ID 与整理数据库不参与云备份或跨设备迁移，以免在其他手机上对应到不同照片。
- Android 17 模拟器回归不能替代厂商真机验证；Android 16 仍需真机或独立系统镜像验证。
