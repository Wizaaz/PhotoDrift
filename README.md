<div align="center">

# 拾光整理 · PhotoDrift

一张一张，整理手机里的照片。

**[下载 1.0 正式版 APK](https://github.com/Wizaaz/PhotoDrift/releases/download/v1.0/PhotoDrift-1.0.apk)**　·　[发行说明](https://github.com/Wizaaz/PhotoDrift/releases/tag/v1.0)　·　[校验文件](https://github.com/Wizaaz/PhotoDrift/releases/download/v1.0/PhotoDrift-1.0.apk.sha256)

Android 16 及以上　·　本地处理　·　无需联网

<img src="docs/images/review.png" width="23%" alt="逐张整理"> <img src="docs/images/details.png" width="23%" alt="翻到背面查看拍摄信息"> <img src="docs/images/filmstrip.png" width="23%" alt="时光胶片"> <img src="docs/images/wall.png" width="23%" alt="深色照片墙">

<sub>整理页、照片背面、时光胶片与照片墙。界面示例使用合成图片。</sub>

</div>

## 从一张照片开始

打开拾光整理，选择允许访问的照片。可以一次只整理旅行相册，也可以从整个图库开始。每次打开，应用会记住上次整理到的位置。

| 手势 | 整理页上的操作 |
| --- | --- |
| 上滑 | 看下一张 |
| 下滑 | 回到上一张 |
| 左滑 | 收藏 |
| 右滑 | 放入待回收队列 |
| 轻点 | 打开大图，双指缩放查看细节 |
| 双击 | 翻到背面查看拍摄信息，再次双击翻回 |
| 长按 | 暂时隐藏菜单和日期，松手恢复 |
| 双指捏合 | 展开时光胶片，继续捏合进入照片墙 |

照片周围的留白也能滑动。拖动时，上方会显示即将执行的操作。改变主意时，把照片拖回中央再松手。

如果照片无法读取或读取超时，点「重试」可以重新加载。也可以点「暂时跳过」或上滑继续整理。跳过不会改动原图、收藏和待回收状态，也不会把待整理的照片计入已整理进度。本轮结束时可以重试跳过的照片，刷新图库也会让它们重新进入整理列表。收藏夹和待回收列表中可点「下一张」继续浏览，只剩一张时可返回整理页。

**右滑后原图仍在系统相册中。** 打开右上角「更多 → 待回收」检查队列，可以撤回单张。选择「全部回收」并通过 Android 系统确认后，照片才会移入系统回收站。保留期限由设备决定。

## 找到想整理的那一段

- **按相册**　轻点左上角进度环切换相册。选择「全部相册」即可返回完整图库。
- **按时间**　在「更多 → 按时间整理」选择起止日期，结束当天也包含在内。照片缺少拍摄日期时，使用加入相册的日期。
- **自己挑选**　在「更多 → 选择照片」中指定这一轮要看的照片。按日期或指定照片重新整理后，会回到全部相册范围。
- **快速跳转**　在胶片中左右滑动或拖动下方刻度。在照片墙中上下浏览，点选一张照片继续整理。跳过的照片保留原来的状态，按系统返回键可取消跳转。

首次读取时照片会随机排列。刷新图库只追加新照片，保留已有进度。主动重新整理会保留收藏并排除待回收照片。

## 收藏、撤销与回看

刚收藏或标记待回收后，打开「更多」，轻点缩略图旁的撤销操作。继续翻图、切换列表或刷新后，最近一次撤销入口会消失。下滑回看不会撤销收藏。

收藏夹和待回收列表覆盖整个可访问图库。进入列表后，轻点左上角网格图标可查看总览。两个列表中的上下滑动用于前后浏览，左右滑动按下表处理。

| 所在列表 | 左滑 | 右滑 |
| --- | --- | --- |
| 收藏夹 | 保持收藏，继续浏览 | 加入待回收 |
| 待回收 | 改为收藏 | 保持待回收 |

应用会尝试通过 Android MediaStore 同步系统收藏。仅授权部分照片时，系统可能拒绝同步。不同厂商的相册对收藏标记的显示也可能不同。

## 外观与隐私

「更多 → 外观」提供跟随系统、浅色和深色模式，以及 11 种主题色。轻点日期旁的色样可查看和复制照片配色。

照片读取、配色提取和整理记录都在设备上完成。应用没有申请网络权限，不上传照片，也不提供云同步。当前版本仅整理照片。

**卸载前请留意**，本地进度、应用内收藏记录与待回收队列会随卸载清除。整理数据库不参与云备份或跨设备迁移。已经同步到系统相册的操作不会随卸载撤销。

## 安装与升级

下载发行页的 `PhotoDrift-1.0.apk`，在 Android 16 或更新版本的设备上打开安装。可用同页的 SHA-256 文件校验下载内容。

1.0 沿用 0.9.9 至 0.9.12 系列的包名 `com.wizaaa.photodrift.preview` 和签名证书，支持同签名覆盖安装。包名中的 `.preview` 用于保留升级兼容性。早期版本 `com.wizaaa.photodrift` 可与 1.0 并存，两者的整理进度、权限和队列各自独立，系统相册中的操作会影响同一批照片。

## 从源码构建

应用使用 Java、Android 原生 View、MediaStore、SQLite 和 AndroidX DynamicAnimation。请准备 JDK 17、Android SDK Platform 37 和 Build Tools 36.0.0。用 Android Studio 打开仓库根目录，或设置好 `ANDROID_HOME` 后运行以下命令。首次构建需要下载依赖。

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
./gradlew assembleRelease
```

Windows 下使用 `gradlew.bat`。调试包和发行包分别输出到 `app/build/outputs/apk/debug/` 和 `app/build/outputs/apk/release/`。

为兼容既有安装，GitHub 发行包使用原构建机的 Android Debug 证书签署 Release 构建。仓库不包含私钥。其他机器自行构建的 APK 通常无法直接覆盖 GitHub 发行包。

### 设备测试

请使用装有合成照片的专用模拟器。部分测试会修改收藏和待回收状态，`tools/verify_emulator.py` 还会重置测试应用的数据。

```sh
./gradlew assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e suite stage com.wizaaa.photodrift.test/com.wizaaa.photodrift.ViewerTestRunner
```

将 `stage` 换成 `swipe`、`handoff`、`favorites` 或 `review_navigation` 可分别检查滑动、连续换图、收藏和浏览历史。授权测试应用读取照片后，用 `unreadable` 检查读取失败后的重试、连续跳过和进度保护，用 `preview` 检查预览清晰度和备用解码的方向与尺寸。完整入口见 [ViewerTestRunner](app/src/androidTest/java/com/wizaaa/photodrift/ViewerTestRunner.java)。

## 致谢

操作图标来自 [Phosphor](https://phosphoricons.com/)，轮廓插值使用 [Morphicons](https://www.morphicons.com/)。部分弹出动画和圆角响应改编自 [prism_ui](https://github.com/chen08209/prism_ui) 的 GPL-3.0 代码。详见[第三方声明](third_party/NOTICE.md)和[随包许可](app/src/main/assets/licenses/)。

早期 Flutter 底栏实验保存在 [flutter_dock](flutter_dock/)，当前 Android 构建无需 Flutter。历次设计记录和发行说明见 [docs](docs/)。
