# 拾光整理 · PhotoDrift

在手机上离线整理相册。每次看一张照片，滑动即可浏览、收藏或标记待回收。整理进度保存在本机，下次打开可以接着看。

**[下载 0.9.8 APK](https://github.com/Wizaaz/PhotoDrift/releases/download/v0.9.8/PhotoDrift-0.9.8.apk)** · [更新说明](docs/releases/v0.9.8.md) · [历史版本](https://github.com/Wizaaz/PhotoDrift/releases)

支持 Android 16 及以上版本（API 36+）。首次打开时可以授权访问所有照片，也可以只允许访问选定的照片。

本分支的 [0.9.9-preview.1 预发行版](https://github.com/Wizaaz/PhotoDrift/releases/tag/v0.9.9-preview.1) 使用独立包名 `com.wizaaa.photodrift.preview`，可以和正式版同时安装。两个版本的整理进度、待回收队列和权限各自独立。系统相册中的收藏和回收操作仍会影响同一批照片。完成下方的 Flutter AAR 构建后，运行 `./gradlew assemblePreview` 即可生成预览包。

## 整理照片

| 手势 | 整理 | 收藏夹 | 待回收 |
| --- | --- | --- | --- |
| 上滑 | 下一张 | 下一张收藏 | 下一张待回收 |
| 下滑 | 沿浏览记录返回 | 上一张收藏 | 上一张待回收 |
| 左滑 | 收藏 | 保持收藏并看下一张 | 改为收藏 |
| 右滑 | 加入待回收 | 加入待回收 | 保持待回收 |

照片周围的空白处也能滑动。拖动时，照片上方的圆环会显示操作进度。轻点照片可从原位打开详情，双击或双指缩放，放大后可以拖动查看。恢复到整张照片后，下拉可回到整理页，轻拉松手则回弹。点日期旁的色样可查看并复制照片配色。

**右滑不会立即删除原图。** 在「更多 → 待回收」中可以撤回单张，或点「全部回收」并通过 Android 系统确认，将照片移入系统回收站。取消确认会保留队列。超过 1000 张时分批处理。系统回收站的保留时间由设备决定。

收藏操作会尝试通过 Android MediaStore 同步到系统相册。仅授权部分照片时，系统可能拒绝同步。不同厂商的相册对收藏标记的显示可能不同。

## 选择整理范围

- **相册**　点左上角进度环或「更多 → 按相册整理」。所选相册会保留到下次启动，选择「全部相册」可返回完整图库。
- **日期**　在「更多 → 按时间整理」选择起止日期，包含结束当天。缺少拍摄日期时使用加入相册的日期。
- **指定照片**　在「更多 → 选择照片」中选择本机照片。选择成功或按日期重新整理后会回到全部相册范围。
- **增量刷新**　首次读取时随机排序。刷新只追加新照片，保留已有进度。主动重新整理会保留收藏并排除待回收照片。
- **收藏夹与待回收**　点右上角「更多」，第一排会显示两个列表和各自的张数。进入任一列表后，点左上角的网格图标打开总览，点箭头返回整理。这两个列表覆盖整个图库，不受当前整理范围限制。

## 外观与隐私

「更多 → 外观」提供跟随系统、浅色和深色模式，以及包括纯黑、纯白在内的 11 种主题色。浅色使用浅灰背景和白色控件，深色主屏使用纯黑背景。整理页底部中央是收藏和待回收，两侧是上一张和下一张。按住按钮或滑动照片时，对应的按钮会展开显示操作名称。按住后滑出原按钮即可取消。

照片读取、配色提取和整理记录都在本机完成。应用不上传原图，不提供云同步、视频整理或重复照片识别。卸载会清除应用内的进度、收藏记录和待回收队列，系统相册中的照片仍保留。应用数据库不参与云备份或跨设备迁移。

## 在 Android Studio 中运行

1. 用 Android Studio 打开本目录，安装 Android SDK Platform 37.0 与 Build Tools 36.0.0，让 Gradle 同步。
2. 使用 Flutter 3.47.2，并通过 Android SDK Manager 安装 NDK 28.2.13676358。在 `flutter_dock` 中运行 `flutter pub get` 和 `flutter build aar --no-profile --target-platform android-arm64,android-x64`。Windows 可从项目根目录运行 `.\tools\build_flutter_dock.ps1`。
3. 连接 Android 16 / 17 手机，启用开发者选项和 USB 调试，运行 `app`；或者在已配置 SDK 的电脑上执行 `./gradlew assembleDebug`。
4. 首次启动点击“选择照片”。安装包在 `app/build/outputs/apk/debug/app-debug.apk`。

项目使用 Java、Android 原生 View、MediaStore、SQLite 和 Google AndroidX DynamicAnimation。整理页通过 Flutter add-to-app 加载[照片操作按钮](flutter_dock/lib/src/photo_actions.dart)。首次构建需要下载工具和依赖，应用运行时不需要联网。

图标组件依赖的 prism_ui 版本记录在 `flutter_dock/pubspec.lock`。[弹簧动画](flutter_dock/lib/src/prism/dock_spring.dart)改编自 prism_ui 的 NavigationDock，沿用 [prism_ui 的 GPL-3.0 许可证](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/LICENSE)。

应用内操作图标来自 [Phosphor](https://phosphoricons.com/)，变形轮廓由 [Morphicons](https://www.morphicons.com/) 生成。更新图标资产时运行 `npm install --prefix .toolchains/morphicons --ignore-scripts morphicons@2.0.2 @phosphor-icons/core@2.1.1 svgpath@2.6.0`，再运行 `node tools/generate_morph_icons.mjs`。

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
.\tools\build_flutter_dock.ps1
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

项目使用 AGP 9.2.0、Gradle 9.4.1 和 JDK 17。运行 `./gradlew assembleRelease testDebugUnitTest lintRelease` 构建发行包并检查代码。发行包目前沿用本机测试签名以兼容已有安装。换用其他密钥构建的 APK 无法直接覆盖安装。正式上架前应独立管理签名密钥。

## 测试

在 `flutter_dock` 目录执行 `flutter test`。Android 单元测试覆盖手势判定、浏览历史、相册分组、日期范围、缩放几何及弹簧曲线。

设备测试请使用带合成照片的专用模拟器。先构建 Flutter AAR，再从仓库根目录执行以下命令。把 `transitions` 换成表中的其他套件名即可单独运行。

```powershell
.\gradlew.bat assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e suite transitions com.wizaaa.photodrift.test/com.wizaaa.photodrift.ViewerTestRunner
```

| 套件 | 检查范围 |
| --- | --- |
| `transitions` | 菜单中途关闭、页面快速切换、延迟解码和底栏交接 |
| `system_bars`、`layout` | 系统栏边界、按钮文字、空列表和浏览恢复 |
| `stage`、`feedback` | 极端长宽比、空白区域手势、主题对比度和操作反馈 |
| `swipe`、`handoff` | 拖动取消、换图、连续操作和写入失败 |
| `favorites`、`review`、`review_navigation` | 系统收藏、队列升级、增量刷新和浏览边界 |
| `preview`、`motion`、`navigation` | 解码质量、布局次数、帧指标和大图库切换 |

`tools/verify_emulator.py` 使用专用的 `PhotoDrift_API37` 模拟器，会重置其中的应用数据。脚本依赖 Pillow 和 `ANDROID_HOME`。截图、录像及测试日志写入 `qa-output/`。旧版设计和性能记录保留在 [docs](docs/)。
