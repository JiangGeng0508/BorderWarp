# BorderWarp

Minecraft **1.21.1 / NeoForge 21.1.268 / Java 25** 的独立世界环绕 mod，无额外前置。当前是可运行的开发原型。

选择环绕世界后，X、Z 两个方向首尾相接，Y 保持不变。世界在拓扑上是二维环面，画面仍是平直的 Minecraft 世界。跨过东边回到西边，跨过南边回到北边，四个角也能同时环绕。边界外发送对侧真实区块的客户端映像，包含方块、群系、光照和方块实体，使用原版区块渲染。

## 安装与配置

客户端和服务端均须安装相同版本。单人游戏也可使用。将 `build/libs/borderwarp-1.0.0.jar` 放入 `mods`。

单人游戏在 **创建新的世界 → 世界 → 世界类型** 中选择 **环绕世界**。专用服务器在创建新存档前，于 `server.properties` 中设置 `level-type=borderwarp:wrapped`。世界类型随存档保存，重开和“重新创建”都能识别它。

默认世界类型仍是原版普通世界。普通世界使用原有坐标和 Voxy 缓存。旧版本仅凭全局配置启用过环绕的存档没有世界类型标记，升级后也按普通世界打开。

首次启动世界后生成 `config/borderwarp-server.toml`。本项目使用的 NeoForge 版本还支持在 `<世界目录>/serverconfig/borderwarp-server.toml` 放置该文件，覆盖实例配置。单人世界目录是 `saves/<世界名>`；专用服务器默认是 `world`。客户端从服务器接收边界，不以本机配置决定拓扑。

```toml
boundaryHalfSize = 10000
enableChunkWrapping = true
dimensions = ["minecraft:overworld"]
chunksPerTick = 8
refreshTicks = 100
```

- 范围为 **最小值包含、最大值不包含**。默认实际区域为 `[-10000, 10000) × [-10000, 10000)`，长宽各 20000 方块。
- `boundaryHalfSize` 必须是 16 的倍数，至少 128。底层 `WrapBounds` 仍支持偏移矩形，服务端配置统一使用居中正方形。
- `dimensions` 可加入其它原版或模组维度的完整 ID；未列出的维度保留正常行为。各启用维度使用同一组范围，不自动按下界比例缩放。
- `enableChunkWrapping` 是环绕世界的总开关。范围和维度列表在该世界启动时读取，修改后须重启。关闭开关会暂停逻辑归一、镜像发送、方块碰撞和寻路视图，恢复开关后仍使用存档原先选择的世界类型。
- 在环绕世界沿用旧测试配置的居中边界时，将原来的 `minX/maxX/minZ/maxZ` 换算成 `boundaryHalfSize`。偏移矩形配置需要自行适配。
- 修改范围会改变坐标之间的对应关系，不会搬迁已有建筑，也不会重新生成既有地形。
- `chunksPerTick` 限制每名玩家每刻新请求的区块数及发送的完整映像数。每个维度最多同时等待 64 个新区块生成任务。
- 镜像来源加载失败时退避重试。视距、所在区块或显示坐标系变化时重新计算订阅。
- 方块更新会标记对应映像刷新；`refreshTicks` 另控制周期性完整快照，补充光照、群系、方块实体状态。映像多或网络慢时刷新可能排队。

这里的边界独立于原版 `/worldborder`。原版边界应保持在环绕区域之外，否则其碰撞和伤害依然生效。

## 实现与兼容性

服务端只以真实区块作为游戏数据源；客户端映像不保存为另一份地形。已加入世界的实体在 `Entity.setPosRaw` 写入路径立即归一，普通新实体在注册前归一。主路径不调用实体传送、不改 WorldBorder；tick 末尾仅保留带警告的静默写入兜底。生成阶段的临时生物保留生成局部坐标，避免访问生成邻域之外的区块。基础挖掘/使用方块的请求转换到真实坐标，原有距离校验保留并改为环面距离。

实体追踪使用最短环面距离，客户端将远端实体放到距离玩家最近的周期映像。客户端维护连续的显示坐标，在网络边界转换玩家、区块、光照、方块事件和实体坐标。跨界只更新显示偏移量，复用同一批区块、光照和渲染网格；服务端延续已有区块订阅，避免跨界集中重发。生物切换周期映像时，其当前位置、历史位置与插值目标一起平移，不在每一步插值中重新取模。载具及其乘客同样保持连续显示坐标。环绕预设沿用原版噪声地形、群系和区块格式，主世界的生成器 ID 为 `borderwarp:wrapped`，打开此类存档需要安装 BorderWarp。

这还不是“所有系统都完整周期化”的正式版本，兼容性边界如下：

- 保留原版/模组地形生成。两侧地形内容能正确接上显示，但高度、群系、结构不会自动变成周期噪声，接缝可能出现断崖。
- 首次接近边界仍需异步生成和接收对侧区块。跨界本身不再复制整圈区块或清空光照队列，但尚未收到的区块仍需补齐；映像周期刷新也有带宽成本。
- 已实现方块碰撞的环绕视图及寻路区域对侧真实区块访问。A* 的目标映像、启发式和跨界后的路径节点推进仍需扩展；不能把“读到对侧地形”当作完整 AI 环绕。实体空间查询、实体间碰撞、拾取、投射物命中、爆炸以及红石/活塞也需逐项适配。
- 一个实体只显示距离玩家最近的周期映像；视距超过世界半宽时，地形可以重复，实体不会在多个映像中同时出现。
- 任意模组直接访问 `ServerChunkCache`、保存绝对坐标、使用自定义交互包、特殊方块实体同步或辅助光照时，可能需要适配。地图、领地、传送及跨维度系统也需要逐项验证。
- 已针对 Sodium 0.8.13、Voxy 0.2.20-beta、Sable 2.0.6 组合加入区块加载与渲染就绪回归；这不覆盖移动子世界的全部行为。Embeddium、Iris、光影及其它整合包组合仍需单独验证。远端声音、粒子等效果尚未完整映射。
- 专用联动按已验证的版本启用，目前为 Sable 2.0.6、Create Simulated 1.3.2 和 Voxy 0.2.20-beta+neoforge。未知版本会跳过对应联动。安装了无法兼容的 Sable 时，服务端暂停世界环绕以保留地块地址。
- `ServerChunkCache` 公共加载入口归一到真实区块，`ChunkMap.save` 拒绝边界外地形存盘。原版生成邻域仍可能创建临时依赖；未重写整个生成依赖图，也未统一拦截 POI/实体/第三方存储。

客户端 F3 等直接读取实体坐标的界面显示连续坐标，跨界后可能超出配置范围；服务端坐标与存档仍处于真实区域。对外使用客户端坐标时，可用边界的 `wrapX`、`wrapZ` 或 `Topology.canonical` 转回真实坐标。自定义网络包需要进行同样的坐标转换。

供其它模组适配的入口是 `Topology.bounds(level)`、`Topology.canonical(level, pos)` 和 `Topology.nearest(level, position, reference)`。

Sable 的子世界方块存放在同一 `Level` 的专用坐标区域。BorderWarp 通过容器的 `inBounds` 识别整个保留区（包含尚未分配的地块），保留区内的方块、计划刻、区块、实体位置和网络坐标使用原始地块地址。组装边界外显示的地形时，Sable 从对应的真实区块读取方块和箱子，清除原方块后也向该区块发送更新。跨缝移动时服务端归一子世界的世界坐标，客户端在玩家附近的映像中插值。已加载的真实区块可以沿用相邻周期映像的 tick 范围，使法杖拖拽时子世界保持激活。

原生关节连接的子世界按连通组一起平移，保留相对位置。固定在地形上的组件留在原生物理坐标系中。

完整文件清单、已核实的 official 映射、构建和 Mixin 配置片段、已知风险与自动化验证清单见 [核心框架说明](docs/wrapping-core.md)。坐标分层背景见 [代码逻辑说明](docs/architecture.md)。

## 构建与验证

构建需要 JDK 25，客户端和服务端也需要使用 Java 25 启动。执行以下命令前，请将 `JAVA_HOME` 指向 JDK 25。

```powershell
.\gradlew.bat build
.\gradlew.bat runGameTestServer -PwithGameTests
.\gradlew.bat runClient
```

`build` 运行坐标和缓存命名测试。`runGameTestServer -PwithGameTests` 在真实服务端验证世界类型列表、专服预设选择、存档编解码，以及跨界读写、方块实体坐标、计划刻、乘客状态、交互距离和网络包。测试代码及测试结构位于单独的 `gametest` source set，不进入发布 jar。GameTest 默认在随机世界坐标生成结构，因此测试仅在同步断言期间启用各自的局部拓扑。

Sable 2.0.6 的真实组装回归可运行 `./gradlew.bat runGameTestServer '-PsableJar=实际的Sable模组路径.jar'`，验证边界外组装后的方块、箱子物品、地块计划刻，以及真实区块与原版边界外区块的隔离。客户端回归运行 `./gradlew.bat runClient -PsmokeTest -PsableAssemblyTest`，需先将 Sable 放入 `run-smoke-client/mods`。它验证真实组装与子世界追踪、客户端方块和箱子到达，以及三个显示偏移下的单方块和区段更新。成功标记为 `SABLE ASSEMBLY COMPLETE PASS`，截图为 `run-smoke-client/screenshots/sable-assembly.png`。

跨缝移动回归使用 `./gradlew.bat runClient -PsmokeTest -PsableSeamTest`，需在 `run-smoke-client/mods` 安装 Sable 和包含 Simulated 的航空学整合包及其依赖。它在 X=130 组装子世界，检查四边、四角及三个显示周期的插值和渲染包围盒，再通过创意物理法杖的服务端入口往返拖过 X=128，核对两端的实例与落点。成功标记为 `SABLE SEAM COMPLETE PASS`。

可重现的客户端烟雾测试：

```powershell
.\gradlew.bat runClient -PsmokeTest
```

仅检查普通客户端启动可执行 `.\gradlew.bat runClient -PstartupTest`。它使用正常的 `run/mods` 与 `run/config`，不打开存档；必须到达主菜单、结束加载遮罩并稳定运行 40 tick，才记录 `STARTUP COMPLETE PASS` 并退出。此检查与进入世界后的区块回归分开，不能用其中一项代替另一项。

此模式使用独立的 `run-smoke-client` 目录，自动新建一次性测试世界，设置 `[-128,128)` 范围、彩色跨缝平台、箱子和羊，测试对侧区块接收、跨缝挖掘、行走以及乘船，并保存 `screenshots/before-crossing.png`、`after-crossing.png`、`boat-crossing.png`。随后自动覆盖 X/Z 双向、四角和重复往返，检查跨界前后是否保留同一批区块与网格，并记录跨界处理耗时及实际帧间隔。一只红色羊持续往返穿越接缝，测试逐帧检查其位置、历史位置、插值目标及实体身份。脚本跨界额外包含位置校正，以覆盖客户端预测误差。日志中的 `SMOKE ... PASS/FAIL` 和 `SEAM ... PASS/FAIL` 记录验证结果。此模式只用于开发，不会在正常启动或发布 jar 中运行。

烟雾测试自动关闭主音量。在最小半边长 `128` 下，还会从中心沿 X/Z 正反方向及四条对角线实际按键直线飞行，每个移动轴行进至少 `409.6` 方块，连续跨越两条相邻边界，中途不修改玩家位置。附近红色羊随玩家移动，逐 tick 检查实体身份、位置、历史位置、插值目标和网络编解码基准，并核对每条路线结束时的服务端坐标。
可用 `.\gradlew.bat runClient -PsmokeTest -PtraversalTest` 跳过挖掘和乘船前置，直接运行长距离路线及后续接缝回归。

实体收包回归还覆盖附近生物在 X/Z 双向连续移动、跨缝绝对包与后续相对包、三个显示偏移，以及直接调用生物/船的插值入口。可将 Sable 放入 `run-smoke-client/mods` 后执行同一烟雾测试，检查其替换收包流程时普通世界生物的插值；这不代表已验证移动子世界本身的环绕。Sodium 使用独立网格，测试会明确跳过原版网格身份检查，另行验证已加载区块的身份保留。

区块加载专项回归使用 `.\gradlew.bat runClient -PsmokeTest -PchunkLoadingTest`，在独立的 `run-chunk-smoke` 目录中创建一次性世界。将需要联调的模组放入该目录的 `mods`。测试覆盖 4 和 12 区块视距下四边、四角的跨界前后共 32 个完整视野，随后正反向持续按键斜飞，每个轴至少移动 409.6 格并跨越两条相邻边界；安装 Sodium 时还检查其实际渲染就绪集合，避免把“区块对象存在但不渲染”误判为成功。完成标记为 `CHUNKS COMPLETE PASS`。卸载包在客户端入口统一转换到显示坐标，让原版缓存、光照队列及 Sodium 的卸载回调使用同一坐标；过期的可见区块卸载会在这些回调之前拦截。

普通出生流程回归可执行 `./gradlew.bat runClient -PnaturalChunkTest`，使用独立的 `run-natural-chunks` 目录。将联调模组及配置放入该目录的 `mods`、`config`；它保留普通难度、自然刷怪和结构生成，不预建平台或传送玩家。也可用 `-PnaturalWorld=<存档目录名>` 打开该测试目录 `saves` 下的环绕世界副本，用 `-PnaturalRunDir=<目录>` 切换隔离实例。测试持续监测服务端 tick，飞行跨界后核对完整视野及 Sodium 渲染就绪状态，通过标记为 `NATURAL CHUNKS COMPLETE PASS: missing=[]`。服务端超过 15 秒不推进时保存 `server-stall-threads.txt` 并终止测试进程；请只使用可丢弃的副本。

Voxy 0.2.20-beta 在环绕维度使用客户端显示区块生成 LoD，按世界和边界配置隔离缓存，并暂停真实坐标的服务端 LoD 同步、远处实体代理和后台区块生成。支持区段复用的 NeoVoxy 构建会核对方块状态、群系、天光和方块光。周期映像或刷新包与缓存输入匹配时，可直接将已有体素及四级降采样结果写入当前显示坐标。每个环绕世界最多保留 256 份区段转换结果，默认 RocksDB 存储在关闭世界时保存，下次进入可继续命中。旧 LoD 库可直接使用，复用记录随区段摄取逐步建立。

使用 `./gradlew.bat runClient -PvoxySmoke '-PvoxyJar=<Voxy jar 路径>' '-PsodiumJar=<Sodium jar 路径>'` 在 `run-voxy-smoke` 以 4 区块视距验证缓存隔离、跨界后复用 LoD 引擎和区块，以及批量方块更新。测试还会在同一客户端分别重开普通和环绕存档，检查两端拓扑与 Voxy 数据库。支持区段复用的构建还会检查缓存启用范围并记录实际命中次数。成功标记为 `VOXY SMOKE COMPLETE`。

生成及反序列化实体在 `PersistentEntitySectionManager.addEntityWithoutEvent` 的注册入口归一坐标。不能等到 `Entity.onAddedToLevel` 后再移动：NeoForge 的 `setPosRaw` 会为已注册实体同步加载目标区块，可能在区块 FULL 生成回调里形成循环等待。和平难度的平台烟雾测试不能替代普通出生和实体生成流程。

手工验收还应覆盖 X/Z 正负方向、四角、鞘翅、高速投射物、乘客树、重登、切换维度、多客户端、范围变更以及目标整合包。
