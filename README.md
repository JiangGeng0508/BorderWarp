# BorderWarp

Minecraft **1.21.1 / NeoForge 21.1.268 / Java 25** 的独立世界环绕 mod，无额外前置。当前是可运行的开发原型。

X、Z 两个方向首尾相接，Y 保持不变：世界在拓扑上是二维环面，画面仍是平直的 Minecraft 世界。跨过东边回到西边，跨过南边回到北边，四个角也能同时环绕。边界外发送对侧真实区块的客户端映像，包含方块、群系、光照和方块实体，使用原版区块渲染。

## 安装与配置

客户端和服务端均须安装相同版本。单人游戏也可使用。将 `build/libs/borderwarp-1.0.0.jar` 放入 `mods`。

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
- `enableChunkWrapping`、范围和维度列表在世界启动时固定，修改后须重启世界/服务器。配置不合法时启动失败并给出原因。关闭开关会同时关闭逻辑归一、镜像发送、方块碰撞和寻路视图。
- 旧的 `enabled/minX/maxX/minZ/maxZ` 配置不再读取；升级旧测试世界时须显式转换成等价半边长，偏移矩形配置需要自行适配。
- 修改范围会改变坐标之间的对应关系，不会搬迁已有建筑，也不会重新生成既有地形。
- `chunksPerTick` 限制每名玩家每刻新请求的区块数及发送的完整映像数。每个维度最多同时等待 64 个新区块生成任务。
- 方块更新会标记对应映像刷新；`refreshTicks` 另控制周期性完整快照，补充光照、群系、方块实体状态。映像多或网络慢时刷新可能排队。

这里的边界独立于原版 `/worldborder`。原版边界应保持在环绕区域之外，否则其碰撞和伤害依然生效。

## 实现与兼容性

服务端只以真实区块作为游戏数据源；客户端映像不保存为另一份地形。已加入世界的实体在 `Entity.setPosRaw` 写入路径立即归一，普通新实体在注册前归一。主路径不调用实体传送、不改 WorldBorder；tick 末尾仅保留带警告的静默写入兜底。生成阶段的临时生物保留生成局部坐标，避免访问生成邻域之外的区块。基础挖掘/使用方块的请求转换到真实坐标，原有距离校验保留并改为环面距离。

实体追踪使用最短环面距离，客户端将远端实体放到距离玩家最近的周期映像。客户端维护连续的显示坐标，在网络边界转换玩家、区块、光照、方块事件和实体坐标。跨界只更新显示偏移量，复用同一批区块、光照和渲染网格；服务端延续已有区块订阅，避免跨界集中重发。生物切换周期映像时，其当前位置、历史位置与插值目标一起平移，不在每一步插值中重新取模。载具及其乘客同样保持连续显示坐标。内部采用事件、小范围 Mixin、原版区块包和原版渲染，不替换存档格式、区块生成器或整个世界渲染器。

这还不是“所有系统都完整周期化”的正式版本，兼容性边界如下：

- 保留原版/模组地形生成。两侧地形内容能正确接上显示，但高度、群系、结构不会自动变成周期噪声，接缝可能出现断崖。
- 首次接近边界仍需异步生成和接收对侧区块。跨界本身不再复制整圈区块或清空光照队列，但尚未收到的区块仍需补齐；映像周期刷新也有带宽成本。
- 已实现方块碰撞的环绕视图及寻路区域对侧真实区块访问。A* 的目标映像、启发式和跨界后的路径节点推进仍需扩展；不能把“读到对侧地形”当作完整 AI 环绕。实体空间查询、实体间碰撞、拾取、投射物命中、爆炸以及红石/活塞也需逐项适配。
- 一个实体只显示距离玩家最近的周期映像；视距超过世界半宽时，地形可以重复，实体不会在多个映像中同时出现。
- 任意模组直接访问 `ServerChunkCache`、保存绝对坐标、使用自定义交互包、特殊方块实体同步或辅助光照时，可能需要适配。地图、领地、传送及跨维度系统也需要逐项验证。
- 尚未验证 Sodium/Embeddium、Iris、光影和具体整合包；没有声明对这些组合的兼容保证。远端声音、粒子等效果尚未完整映射。
- `ServerChunkCache` 公共加载入口归一到真实区块，`ChunkMap.save` 拒绝边界外地形存盘。原版生成邻域仍可能创建临时依赖；未重写整个生成依赖图，也未统一拦截 POI/实体/第三方存储。

客户端 F3 等直接读取实体坐标的界面显示连续坐标，跨界后可能超出配置范围；服务端坐标与存档仍处于真实区域。对外使用客户端坐标时，可用边界的 `wrapX`、`wrapZ` 或 `Topology.canonical` 转回真实坐标。自定义网络包需要进行同样的坐标转换。

供其它模组适配的入口是 `Topology.bounds(level)`、`Topology.canonical(level, pos)` 和 `Topology.nearest(level, position, reference)`。

Sable 的子世界方块存放在同一 `Level` 的专用坐标区域。BorderWarp 通过容器的 `inBounds` 识别整个保留区（包含尚未分配的地块），保留区内的方块、计划刻、区块、实体位置和网络坐标使用原始地块地址。组装边界外显示的地形时，Sable 从对应的真实区块读取方块和箱子，清除原方块后也向该区块发送更新。跨缝移动时服务端归一子世界的世界坐标，客户端在玩家附近的映像中插值。已加载的真实区块可以沿用相邻周期映像的 tick 范围，使法杖拖拽时子世界保持激活。

完整文件清单、已核实的 official 映射、构建和 Mixin 配置片段、已知风险与自动化验证清单见 [核心框架说明](docs/wrapping-core.md)。坐标分层背景见 [代码逻辑说明](docs/architecture.md)。

## 构建与验证

构建需要 JDK 25，客户端和服务端也需要使用 Java 25 启动。执行以下命令前，请将 `JAVA_HOME` 指向 JDK 25。

```powershell
.\gradlew.bat build
.\gradlew.bat runGameTestServer -PwithGameTests
.\gradlew.bat runClient
```

`build` 运行纯坐标测试；`runGameTestServer -PwithGameTests` 在真实服务端验证跨界读写、方块实体坐标、计划刻、乘客状态、交互距离和网络包。测试代码及测试结构位于单独的 `gametest` source set，不进入发布 jar。GameTest 默认在随机世界坐标生成结构，因此测试仅在同步断言期间启用各自的局部拓扑。

Sable 2.0.6 的真实组装回归可运行 `./gradlew.bat runGameTestServer '-PsableJar=实际的Sable模组路径.jar'`，验证边界外组装后的方块、箱子物品、地块计划刻，以及真实区块与原版边界外区块的隔离。客户端回归运行 `./gradlew.bat runClient -PsmokeTest -PsableAssemblyTest`，需先将 Sable 放入 `run-smoke-client/mods`。它验证真实组装与子世界追踪、客户端方块和箱子到达，以及三个显示偏移下的单方块和区段更新。成功标记为 `SABLE ASSEMBLY COMPLETE PASS`，截图为 `run-smoke-client/screenshots/sable-assembly.png`。

跨缝移动回归使用 `./gradlew.bat runClient -PsmokeTest -PsableSeamTest`，需在 `run-smoke-client/mods` 安装 Sable 和包含 Simulated 的航空学整合包及其依赖。它在 X=130 组装子世界，检查四边、四角及三个显示周期的插值和渲染包围盒，再通过创意物理法杖的服务端入口往返拖过 X=128，核对两端的实例与落点。成功标记为 `SABLE SEAM COMPLETE PASS`。

可重现的客户端烟雾测试：

```powershell
.\gradlew.bat runClient -PsmokeTest
```

此模式使用独立的 `run-smoke-client` 目录，自动新建一次性测试世界，设置 `[-128,128)` 范围、彩色跨缝平台、箱子和羊，测试对侧区块接收、跨缝挖掘、行走以及乘船，并保存 `screenshots/before-crossing.png`、`after-crossing.png`、`boat-crossing.png`。随后自动覆盖 X/Z 双向、四角和重复往返，检查跨界前后是否保留同一批区块与网格，并记录跨界处理耗时及实际帧间隔。一只红色羊持续往返穿越接缝，测试逐帧检查其位置、历史位置、插值目标及实体身份。脚本跨界额外包含位置校正，以覆盖客户端预测误差。日志中的 `SMOKE ... PASS/FAIL` 和 `SEAM ... PASS/FAIL` 记录验证结果。此模式只用于开发，不会在正常启动或发布 jar 中运行。

手工验收还应覆盖 X/Z 正负方向、四角、鞘翅、高速投射物、乘客树、重登、切换维度、多客户端、范围变更以及目标整合包。
