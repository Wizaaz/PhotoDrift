# 切图性能检查

用户报告每处理一张照片后都会卡顿。发现的重复工作包括每次重建底部操作控件、多次遍历相册并分配收藏/待回收列表、进度条在布局回调中无条件再次请求布局，以及第一次绘图时才准备位图纹理。

0.3.1 复用同一模式下的控件，集中缓存相册统计并在扫描、状态更新、回收后失效；进度条只在宽度改变时更新布局。相邻图使用两个后台线程按显示区域解码，同一照片的重复加载串行合并，解码后调用 `Bitmap.prepareToDraw()`。日期格式器复用。交付 APK 关闭调试，保留现有签名。

## 方法

专用 Android 17 / API 37 模拟器，1080×2400，SwiftShader 软件图形。`ViewerTestRunner` 的 `navigation` 套件向实际 Activity 放入一万条内存记录，其中前几张使用模拟器内真实的合成测试照片，其余为状态统计记录；这不是一万张原图的解码测试。

在照片已加载后，测量 12 次同步 `render()` 调用，并执行 3 次真实的卡片飞出、状态保存与下一张入场。使用系统 `FrameMetrics` 收集整帧和布局耗时，同时检查操作控件对象是否被保留。测试不以模拟器上的固定毫秒阈值判定通过，控件被重复创建或切图未完成会失败。

对比使用相同的 Debug 构建环境；基线已经包含进度条重复布局修复，未包含控件复用与统计缓存。交付的 Release 包另行执行完整交互回归。

| 指标 | 优化前 | 优化后 |
| --- | ---: | ---: |
| 主线程界面更新 p50 | 51.65ms | 4.98ms |
| 主线程界面更新 p95 | 73.98ms | 37.78ms |
| 操作控件复用 | 否 | 是 |
| 整帧 p50 | 74.62ms | 85.25ms |
| 整帧 p95 | 154.98ms | 177.00ms |
| 布局/测量 p95 | 4.90ms | 3.10ms |
| 整帧样本数 | 96 | 61 |

界面更新耗时不包含异步数据库写入、图片解码、GPU 绘制或完整切图等待时间。整帧结果没有证明改善，不能把主线程耗时下降解读为帧率提升或已经彻底消除卡顿。软件图形模拟器与厂商真机的 GPU、调度和媒体提供者存在差异，仍需要在用户真机验证。

## 复查

构建并安装 Debug 应用及测试 APK 后，在已有合成照片、已授权照片访问的专用模拟器执行：

```powershell
adb -s emulator-5556 shell am instrument -w -r -e suite navigation com.wizaaa.photodrift.test/com.wizaaa.photodrift.ViewerTestRunner
```

回归脚本支持通过 `PHOTODRIFT_APK` 指定 Release APK；非调试包无法使用 `run-as`，在本任务可 root 的专用模拟器上用 `PHOTODRIFT_ROOTED=1` 读取测试状态。脚本会先核实 AVD 和 API，仅用于可丢弃的模拟器数据。

参考：[Google 对位图预上传的说明](https://developer.android.com/reference/android/graphics/Bitmap#prepareToDraw())、[Google 的卡顿诊断指南](https://developer.android.com/topic/performance/issues/render)。
