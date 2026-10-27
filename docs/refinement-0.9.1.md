# 0.9.1 — 稳定的锚点、连续的界面交接

## 审查结论

用户明确要求继续改善胶囊和页面过渡，并授权子代理审查。三份独立只读审查分别覆盖视觉层级、页面交接及原生动效性能，发现并落实：

- 工具宽度硬切会挤动头部：改为固定 192×48dp 宿主、四个 48dp 槽位；整理模式左侧槽不可交互，背景左缘在 48→0dp 之间弹性展开。右侧三个图标位置不变，动画不逐帧改布局。
- 胶囊整体缩放会缩小触点：改为只缩放图标，Spring stiffness 650 / damping .66；背景轻微响应按压，伸展 Spring 520 / .86。选中页面使用反色弱高亮，模式图标约 160ms 淡变；半途反转交换两图并保留混合比例。
- 收藏/待回收硬切及冷图空白：先保留出页照片的无拷贝快照，目标原图就绪后用同一 200ms 进度交接照片、日期和操作区；位移只有 6dp。冷加载时再次切换保留快照，并以 imageGeneration 丢弃过期结果。目标未就绪或交接中禁用图片决定操作，顶部导航仍能反向切换。
- 详情返回清空全部缓存：改为直接保留当前清晰图和邻居缓存；以 MediaStore GENERATION_MODIFIED 检查外部编辑，仅重解码变化的照片，解码期间保留旧图。详情进入经弱引用交接当前预览，不复制 Bitmap，不通过 Binder 发送大图。
- 菜单进入外观、时间和相册时反复开关窗口：复用同一 Dialog 与遮罩。窗口几何保持固定，内部面板通过绘制边界、裁切和透明度在 220ms 内过渡；触摸会结束旧过渡，避免点击已退出内容。关闭动画时显式取消窗口动画。
- 总览与详情使用 Android 官方 `overrideActivityTransition` 成对设置进出关系；总览轻量前进/返回，详情轻微展开/收回。普通逐张手势交接不额外叠加入场。
- 上下浏览按钮去掉常驻圆底，保持 48dp 触点与按压/聚焦反馈；喜欢与回收保留主体。日期与相册根据文字实际宽度换成两行，移除相册固定 88dp 上限。

边界复审进一步修正了：空白槽触摸后压扁不恢复、图标半途反向跳帧、控件 detach 后停在中间状态、冷解码期间移除唯一快照、重复 animator 同时写属性等问题。

## 新增技能跟进

安装自原仓库的 Taste 与 Hallmark，读取应用审查分支。它们主要是网页工具，未将 React、CSS、网页脚手架、桌面字号或网页动画检查器引入 Java Android Views 项目。这里沿用用户指定的照片优先、系统字体、十一种实色主题、无应用标题/额外说明、无渐变及 48dp 原生触点；没有套用网页营销页流程。

- [UI/UX Pro Max](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill)：`rapid chip animation interrupted` 命中可取消状态过渡。模式语义立即正确，取消路径显式归位，不能把正确性寄托在动画结束事件。
- [Taste 原技能](https://github.com/Leonxlnx/taste-skill/blob/main/skills/taste-skill/SKILL.md) 与 [App Screens](https://github.com/Leonxlnx/taste-skill/blob/main/skills/taste-skill/references/app-screens.md)：工具界面的动效表达按压、选中、菜单、弹层等状态；不要求装饰性入场。使用真实界面截图复审。
- [Hallmark 原技能](https://github.com/Nutlope/hallmark/blob/main/skills/hallmark/SKILL.md)：应用分支将动效限定为状态表达，保留已有产品事实和关键动作；这里按原生 App 适配，不使用网页 URL 状态或营销页主题模板。
- [GSAP 官方性能技能](https://github.com/greensock/gsap-skills/blob/main/skills/gsap-performance/SKILL.md) 与 [时间轴技能](https://github.com/greensock/gsap-skills/blob/main/skills/gsap-timeline/SKILL.md)：借鉴变换/透明度优先、统一编排、离场清理；实际实现使用 Android SpringAnimation / ValueAnimator，没有新增 JS 运行时。
- [Open Design](https://github.com/nexu-io/open-design)：是工作台，不是直接替换原生 UI 的单一 skill；仅参考有证据的审查方法。PencilPlaybook 与 Cinematic UI 同名项目的来源/星数不能仅凭截图唯一对应，因此未批量安装。
- [Android Activity API](https://developer.android.com/reference/android/app/Activity#overrideActivityTransition(int,int,int))：使用目标 Activity 上的 OPEN / CLOSE 过渡接口。

## 验证

`-e suite transitions` 检查真实挂接控件、48dp 槽位、背景与图标的半途反向、空白触摸恢复、零弹簧布局、刻意阻塞两条图像解码线程后的连续切换、过期结果隔离、详情返回缓存，以及同窗口弹层交接。

回归现有舞台/材质、四向手势、换图交接、拖动布局和按钮文字测试；另实屏检查黑白主题、大字号、横屏、减少动画和完整页面进出。结果来自 Android 17 专用模拟器，真机刷新率与触感仍由小米设备系统决定。
