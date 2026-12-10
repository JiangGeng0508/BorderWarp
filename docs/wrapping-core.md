# 边界递归核心框架

目标环境：Minecraft 1.21.1 / NeoForge 21.1.268 / Mojang official mappings。保留仓库原有 Java 25 工具链；运行游戏也需 Java 25。

这是在既有区块映像、网络同步和实体追踪实现上的扩展。主路径不调用实体传送，不修改 WorldBorder。寻路目前实现的是对侧地形访问基础，完整环面 AI 不在已完成能力中。

## 坐标和配置

创建世界的「世界类型」列表通过 `minecraft:normal` 标签追加 `borderwarp:wrapped`（环绕世界），首选项仍为原版预设。专服通过 `level-type=borderwarp:wrapped` 选择新存档的类型。

Minecraft 在 `level.dat` 中保存各维度的生成器。环绕预设仅在主世界使用 `WrappedChunkGenerator`，它继承原版噪声生成并使用独立的序列化 ID。服务端在创建任何维度前检查存档中的主世界生成器，只有环绕世界才读取下列拓扑参数。“重新创建”通过同一个生成器识别预设。没有标记的旧存档按普通世界加载。

```toml
boundaryHalfSize = 10000
enableChunkWrapping = true
dimensions = ["minecraft:overworld"]
chunksPerTick = 8
refreshTicks = 100
```

`BoundaryConfig` 使用 `ModConfigSpec`，由 `BorderWarp` 注册为 SERVER 配置。在配置已加载的 `ServerAboutToStartEvent` 校验拓扑，早于世界生成；登录时同步独立的客户端 `Topology.Settings` 快照。单人游戏两端也不共享配置快照。网络协议已升至 4，避免与旧传送路径混用。

采用 `[-H,H)` 半开区间，以免 `+H` 与 `-H` 重复表示同一位置。H 至少 128，且必须是 16 的倍数；10000 满足要求。未对齐时拒绝启动，不能默默将边界舍入。保留任意非对齐半边长会导致区块内部坐标无法保持一一对应，需另做分片拼装。Y 永不变换。

归一公式：`x' = x - floor((x + H) / (2H)) * 2H`，Z 同理。一次跨越多个周期、负数、四角均由同一公式处理。最近显示映像使用 `reference + shortest(position-reference, 2H)`。

Sable 子世界的 plot 坐标不是普通世界映像。`SableCoordinates` 在运行时通过缓存的 MethodHandle 调用 `SubLevelContainer.getContainer(Level)` 和 `inBounds(chunkX, chunkZ)`，不硬编码地址，也不要求目的地已有子世界。未安装 Sable 时不加载其类。`Topology.bounds(level,x,z)` / `chunkBounds(level,x,z)` 对该保留区返回 null；方块与计划刻、区块访问、实体写入、发送/存盘过滤及客户端收包使用这一判断。区块注入同时检查 X/Z，不能只凭单轴是否远离原点判断。客户端在叠加连续视图偏移之前检查 plot 坐标，区段包的各消费者也保留原始 plot 地址。

Sable 的 `LevelAccelerator` 优先查询可见区块 holder。服务端在查询和缓存之前归一普通地形区块坐标。组装搬运保留用于计算方块相对位置的连续坐标，在直接写区块和发送更新时才归一方块地址。跨缝回归预先在边界外加载一块含有不同方块的原版区块，并检查组装只搬运真实区块中的方块和箱子。

Sable 的物理系统会在子世界触及非 tick 区块时将它卸载。`SablePhysicsTicketsMixin` 同时检查真实区块的 tick 状态，并在真实地形已经加载时接受相邻映像的 tick 状态。碰撞数据仍取自真实区块，碰撞体放在 Sable 请求的位置。

原配置 `enabled/minX/maxX/minZ/maxZ` 已替换。旧世界不会自动搬迁建筑；等价居中正方形应显式填写半边长，偏移矩形需另行迁移。

## 模块 A：区块发送与坐标视图

`ChunkMapMixin` 在 `updatePlayerStatus` 和 `updateChunkTracking` 更新每玩家映像队列。`ChunkImages.around` 遍历二维视野，记录边界外的视图 ChunkPos，真实来源则分别通过 `chunkX/chunkZ` 归一，因此同时覆盖四条边及四个角。

原版 `PlayerChunkSender` 的队列只以真实区块为键，无法表示同一来源的不同视图。`MirrorChunks` 因此维护独立的每玩家队列，按预算加载真实来源、等待光照并发送 `ClientboundLevelChunkWithLightPacket`，只修改该包的视图区块头，不修改来源 `ChunkAccess` 的位置。`PlayerChunkSenderMixin` 抑制越界原版发送及跨缝后重复发送。

`EntityPositionMixin` 在已加入世界的 `Entity.setPosRaw` 写入前归一坐标；`setPos`、`move`、`moveTo` 和 `absMoveTo` 共用此入口。实体回调与空间索引看到的坐标已归一。普通新实体在 `ServerLevelMixin` 的 `addEntity/addPlayer` 入口归一，区块反序列化/生成实体流在 `PersistentEntitySectionManagerMixin` 的 `addEntityWithoutEvent` 注册前归一；生成条件检查中的临时实体则保留 WorldGenRegion 局部坐标，避免超出生成依赖数组。不能在 `onAddedToLevel` 之后移动生成实体：NeoForge 会为已加入世界的实体同步加载目标区块，导致 FULL 生成回调等待尚未完成的生成任务。

是否已注册由 `EntityInLevelCallback` 是否仍为 `NULL` 判定，不能依赖 NeoForge 的 `isAddedToLevel`：后者在停止追踪时也会清除，而实体可能仍留在持久化实体管理器中。回归测试显式覆盖清除该标志后立即写入跨界坐标，同时继续验证未注册的生成临时实体不被提前归一。

连续穿越整个世界时，原版真实区块订阅的重叠不代表客户端已收到当前显示坐标下的区块。`PlayerChunkSenderMixin` 因此记录实际发送的真实区块，`MirrorChunks` 跨界后统一平移这份已知集合，并为视野内缺失的真实区域映像补发区块；原版已知集合只按实际发送记录判断，不从订阅推断。否则生物走进缺失显示区块后，客户端会停止该实体的 tick，虽继续收位置包，却表现为停住后跳位。

`ServerPlayer` 本身没有声明 `setPosRaw`，不能向这个子类注入一个只存在于父类的方法。`ServerPlayerMixin` 处理其自身声明的移动统计方法，实际共享位置钩子放在 `EntityPositionMixin`。

`ServerMovementMixin` / `MovementFrames` 为玩家和载具移动包保留连续校验视图：包内比较使用同一坐标系，实体存储始终归一。一个包中多次试探位置写入只在提交时合并净跨界量；在更新区块订阅之前发出 `WrapPayload`，普通包保持原版速度检查。没有调用 `connection.teleport`，也不等待传送确认。

客户端收到 `WrapPayload` 时仅更新 `ClientView` 偏移，本地玩家继续使用预测位置。生物和船在各自 `lerpTo` 保存目标后，将 X/Z 放进实体当前的连续坐标系；其它实体仍由 `ClientPacketListenerMixin` 在 `handleMoveEntity/handleTeleportEntity` 的调用处转换。这样即使 Sable 替换收包调用且不延续 MixinExtras 调用链，普通世界生物的插值目标也不会漏掉转换；Sable 分派子世界之前仍能看到原始网络坐标。相对移动包只有增量，直接对包内数值取模会破坏 `VecDeltaCodec`；转换不修改编解码基准、当前位置、历史位置或插值步数。每个 tick 再由 `ClientImages.updateImages` 按当前位置统一选择玩家附近的最近映像，同时平移历史位置与剩余插值目标。不能按网络目标提前切换映像，也不能在每个插值步骤中重新取模，否则当前/目标位于玩家最近映像切线两侧时会反复跳位，世界内部也能触发。出生包和载具包使用已有对应转换。

`ServerChunkCacheMixin` 归一直接同步加载、立即查询、异步任务入口和 `hasChunk` 的坐标，防止第三方绕过 `Level` 查询得到另一份地形。`ChunkMapMixin.save` 拒绝边界外地形区块写盘。原版生成器仍需要邻域依赖，不能把生成图里的 holder 随意替换为远处真实区块；该部分保留临时生成，风险见下表。

1.21.1 的 `getChunkFuture` 在主线程会等待；实现从工作线程发起该请求，随后在服务端线程轮询结果，避免把名字中的 Future 误认为无条件非阻塞。

## 模块 B：方块碰撞与寻路读取

`CollisionGetterMixin` 注入接口的默认 `getBlockCollisions(Entity,AABB)`。当查询盒及其相邻方块越过边界时，用 `WrappedCollisionView` 创建一次 `BlockCollisions` 遍历。读取指向真实来源区块，形状放置仍使用查询的视图位置，既保留本侧形状，也把对侧形状放在接缝旁边。

直接把对侧世界坐标的 VoxelShape 加到结果中没有效果，因为它距离查询盒一个世界周期。此实现让原版遍历器自动完成正确放置，支持半砖及四角，不调用实体碰撞查询，不与实体碰撞列表混合。客户端使用实际收到的区块映像，不再执行服务端归一。

`PathNavigationRegionMixin` 注入私有 `getChunk(int,int)`。越界请求返回 `level.getChunk(canonicalX,canonicalZ,FULL,true)` 的真实 `ChunkAccess`，不创建映像区块，也不返回越界 `EmptyLevelChunk`。方块状态和流体可使用相同区块局部坐标，方块实体的完整 BlockPos 则单独归一。寻路区域的碰撞视图直接访问来源区块，避免用真实坐标索引仍基于视图位置的区域数组。

此原型同步保证对侧 FULL 区块，可能阻塞寻路线程；上线前应通过有上限的预热 ticket 准备 AI 周边来源区块。这里只解决“能看到对侧地形”。A* 目标映像、节点距离/启发式、路径执行与跨界后路径重基准还需实现，不能宣称完整寻路完成。

`WarpServer.entityTick(EntityTickEvent.Post)` 仅当实体仍然越界时记录 WARN 并通过普通 `setPos` 静默归一。保留速度、Y、坠落距离与乘客关系；该回退逻辑仅从 Post 事件调用。正常移动应不产生 `BorderWarp fallback` 警告。

## 已核实的 1.21.1 映射

从项目 NeoForge 21.1.268 的 Minecraft 源码核对，服务端 GameTest 还会实际触发 Mixin 应用。下表不使用猜测名称；移植其它版本时请根据实际映射确认。

| 目标类 | 方法/签名 | 注入用途 |
| --- | --- | --- |
| `ChunkMap` | `updatePlayerStatus(ServerPlayer,boolean)` | 玩家加入/离开时维护发送队列 |
| `ChunkMap` | `updateChunkTracking(ServerPlayer)` | 玩家视野变化时刷新四边及角落映像 |
| `ChunkMap` | `save(ChunkAccess):boolean` | 拒绝越界地形存盘 |
| `Entity` | `setPosRaw(double,double,double):void` | 已注册实体的主路径归一 |
| `ServerLevel` | `addEntity(Entity):boolean`、`addPlayer(ServerPlayer):void` | 注册前归一，保留生成临时实体坐标 |
| `ServerPlayer` | `checkMovementStatistics(double,double,double):void` | 最短环面位移统计 |
| `ServerGamePacketListenerImpl` | `handleMovePlayer`、`handleMoveVehicle` | 包内连续校验及提交时同步视图 |
| `ServerChunkCache` | `getChunk(int,int,ChunkStatus,boolean)`、`getChunkNow`、`getChunkFutureMainThread`、`hasChunk` | 公共加载与查询入口归一 |
| `CollisionGetter` | `getBlockCollisions(Entity,AABB):Iterable<VoxelShape>` | 方块碰撞视图 |
| `PathNavigationRegion` | 私有 `getChunk(int,int):ChunkAccess` | 对侧真实寻路区块 |
| `ClientPacketListener` | `handleMoveEntity`、`handleTeleportEntity` 内的 `Entity.lerpTo` | 解码后的实体显示目标 |
| `LivingEntity`、`Boat` | `lerpTo(DDDFFI)` 保存目标后 | 直接调用和替换收包路径的连续插值目标 |

## 构建与 Mixin 配置片段

项目使用 ModDevGradle，官方映射是默认映射，因此移除了 `neoForge.parchment` 块。NeoForge 已提供 Mixin / MixinExtras，无需额外添加 ForgeGradle 的 `mixin { add ... }`。实际构建保持仓库 Java 25 目标。

```groovy
plugins {
    id 'java-library'
    id 'net.neoforged.moddev' version '2.0.149'
}
java.toolchain.languageVersion = JavaLanguageVersion.of(25)
neoForge {
    version = project.neo_version
    mods { borderwarp { sourceSet(sourceSets.main) } }
}
tasks.withType(JavaCompile).configureEach { options.encoding = 'UTF-8' }
```

`src/main/templates/META-INF/neoforge.mods.toml` 已有运行时注册：

```toml
[[mixins]]
config="${mod_id}.mixins.json"
```

`src/main/resources/borderwarp.mixins.json` 的核心注册示例（实际文件还包含既有追踪、交互和效果转换）：

```json
{
  "required": true,
  "minVersion": "0.8",
  "package": "com.zinzinc.borderwarp.mixin",
  "compatibilityLevel": "JAVA_25",
  "mixins": [
    "ChunkMapMixin", "ChunkPacketAccessor", "PlayerChunkSenderMixin",
    "ServerChunkCacheMixin", "EntityPositionMixin", "PersistentEntitySectionManagerMixin", "ServerLevelMixin",
    "ServerPlayerMixin", "ServerMovementMixin", "InteractionMixin",
    "CollisionGetterMixin", "PathNavigationRegionMixin"
  ],
  "client": ["client.ClientPacketListenerMixin", "client.ClientWorldPacketMixin"],
  "injectors": { "defaultRequire": 1 }
}
```

## 已知风险与验证清单

Circumnavigate 的官方仓库 README 在本次核对的 `master` 提交 `b056a93047e4e43537c3d34c5c3a949fca9365ff` 中仍把实体的 pathing 列为未来 Alpha 工作，即该版本说明中的寻路尚未完成。来源：[固定提交 README](https://github.com/FamroFexl/Circumnavigate/blob/b056a93047e4e43537c3d34c5c3a949fca9365ff/README.md)，核对日期 2026-12-07。这个证据不能扩展为其它分支、未审计实现或所有发行版的状态，也不能据此认定本框架已解决完整寻路。

| 风险 | 早期自动化验证点 |
| --- | --- |
| 非对齐边界、端点重复、跨多个周期 | 默认 H=10000、H=128、非法 H、负数、小数、四角、周期性与幂等性质 |
| 实体主路径遗漏、生成阶段提前归一 | 写入后不跑 tick 即断言坐标/AABB/区块位置；临时生成生物保持坐标、加入世界时归一；监控 fallback WARN |
| 原版校验中重复归一、网络包顺序 | 真实客户端跨四边/四角并往返；统计 WrapPayload 次数、awaiting teleport 状态及速度/坠落距离；拒绝碰撞后的包也检查偏移 |
| 碰撞形状放在错误坐标 | 对侧实心、半砖、楼梯、栅栏、四角和宽实体；接缝阻挡、沿缝滑动与高速扫掠 AABB |
| 其它方块碰撞路径未统一 | `findSupportingBlock`、窒息、台阶、活塞及自定义方块形状单独覆盖；只拦截 getBlockCollisions 不代表全部完成 |
| 寻路只完成地形读取 | 比较对侧 BlockState/FluidState/BlockEntity/ChunkAccess 身份；另做地面/水生/飞行生物到目标的完整跟踪测试，验证 A* 目标与路径推进 |
| 寻路同步加载卡顿 | 未加载来源区块的多人多生物场景，记录主线程最长等待、每刻生成预算与预热 ticket 生命周期 |
| 临时生成依赖与存盘范围 | 公共缓存同步/异步接口返回同一真实对象；调用 save 验证拒绝越界 ProtoChunk；冷启动、跨界、save-all、重启后解析 region 头确认无新增越界地形条目 |
| POI/实体/第三方存储仍可能越界 | 地形 save 钩子不覆盖所有存储；额外扫描 poi/entities，检查外侧自然生成、模组直接写盘和已存在区块；不自动删除旧数据 |
| 对侧来源不在实体 tick 范围 | 发送 ticket 与模拟 ticket 分开审计，验证跨缝追踪的实体实际继续 tick，而非仅可见 |
| 实体间碰撞与空间索引未周期化 | 跨缝玩家/生物推挤、拾取、投射物、爆炸和范围广播；本次方块碰撞实现不能替代这些测试 |
| 载具、乘客树与位置校正 | 实际移动包测试船/矿车/嵌套乘客、下车、服务端自主载具、原版合法传送及断线重连；校验实例、UUID、速度与连接基准 |
| 视距超过半宽、重复映像 | 同源多映像、四角订阅、迟到卸载、缓存中心移动、断线释放；实体仍只取最近的一个映像 |
| 地形接缝与模组兼容性 | 群系/高度/结构不保证周期连续；第三方绝对坐标包、光照、红石与渲染优化模组分别验证 |

命令：

```powershell
.\gradlew.bat build
.\gradlew.bat runGameTestServer -PwithGameTests
.\gradlew.bat runClient -PsmokeTest
```

单元测试位于 `src/test`；真实 Minecraft 回归位于独立的 `src/gametest`，不进入发布 jar。客户端必须同时检查 `SMOKE` / `SEAM` / `MOB` 日志，不能只看 Gradle 的退出状态。

## 本次实际验证结果（2026-12-07）

- `build` 通过，坐标和视图单元测试通过。发布产物为 `build/libs/borderwarp-1.0.0.jar`。
- `runGameTestServer -PwithGameTests` 通过，16 项服务端集成测试全部通过。包括实际移动被对侧墙阻挡、移除墙后立即跨界、四边/四角半砖形状、寻路真实区块、方块实体、缓存与 future 身份、ProtoChunk/FULL 越界地形拒绝存盘、生成临时实体及故意绕过位置写入后的 Post 兜底。最后一项会刻意产生一条 fallback WARN。
- 最终客户端运行验证了地形接收、跨缝挖掘、正常步行、乘船且不掉乘客，并确认步行跨界没有待确认传送状态。
- 四边/四角与往返的 10 个定向案例均通过，跨界保留原区块，显示位置连续；最终一轮共 12 次跨界、4765 个生物采样，`MOB` / `SEAM` 失败数为 0，最大生物帧间位移约 0.76 格。未放宽原有失败阈值；这些只是本机该次运行的数据。
- 新增 `ClientEntityPacketRegression`：覆盖世界内部 X/Z 双向、多个周期显示坐标、位置与纯旋转包交错、跨缝绝对包后的相对解码，以及历史位置/插值目标平移。固定包序列在旧实现中先复现 256 格瞬移，修复后通过；不依赖随机网络时序来触发。
- 最终 `build runClient -PsmokeTest` 正常保存退出并返回成功。前一轮退出保存阶段曾在 `ChunkMap.processUnloads` 长时间停留，需要结束一次性测试进程；该间歇现象未纳入本次修复，线程记录为 `build/entity-client-shutdown-threads.txt`。
- 服务端日志：`build/entity-server-validation.log`；客户端日志：`build/entity-packet-before.log`、`build/entity-packet-after.log`、`build/entity-final-client.log`。没有运行多人长时间浸泡测试，也没有证明所有存储类型都不存在越界条目。

## 完整 Java 文件列表

下面列出本框架依赖的全部 Java 文件，包含沿用的视图同步、交互和追踪代码。

```text
src/gametest/java/com/zinzinc/borderwarp/test/ClientEntityPacketRegression.java
src/gametest/java/com/zinzinc/borderwarp/test/ClientSeamRegression.java
src/gametest/java/com/zinzinc/borderwarp/test/ClientSmokeTest.java
src/gametest/java/com/zinzinc/borderwarp/test/WarpGameTests.java
src/gametest/java/com/zinzinc/borderwarp/test/WarpSmokeFixture.java
src/gametest/java/com/zinzinc/borderwarp/test/WrappingCoreTests.java
src/main/java/com/zinzinc/borderwarp/BorderWarp.java
src/main/java/com/zinzinc/borderwarp/BorderWarpClient.java
src/main/java/com/zinzinc/borderwarp/BoundaryConfig.java
src/main/java/com/zinzinc/borderwarp/client/ClientImages.java
src/main/java/com/zinzinc/borderwarp/client/ClientView.java
src/main/java/com/zinzinc/borderwarp/client/EntityImageAccess.java
src/main/java/com/zinzinc/borderwarp/mixin/ChunkMapMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/ChunkPacketAccessor.java
src/main/java/com/zinzinc/borderwarp/mixin/client/BoatImageMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/client/ClientEffectPacketMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/client/ClientPacketListenerMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/client/ClientWorldPacketMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/client/LivingEntityImageMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/CollisionGetterMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/EntityDistanceMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/EntityPositionMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/PersistentEntitySectionManagerMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/InteractionMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/LevelAccessorMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/LevelMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/PathNavigationRegionMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/PlayerChunkSenderMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/PlayerMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/ServerChunkCacheMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/ServerLevelMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/ServerMovementMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/ServerPlayerMixin.java
src/main/java/com/zinzinc/borderwarp/mixin/TrackedEntityAccessor.java
src/main/java/com/zinzinc/borderwarp/mixin/TrackedEntityMixin.java
src/main/java/com/zinzinc/borderwarp/network/TopologyPayload.java
src/main/java/com/zinzinc/borderwarp/network/VehicleWarpPayload.java
src/main/java/com/zinzinc/borderwarp/network/WrapPayload.java
src/main/java/com/zinzinc/borderwarp/Topology.java
src/main/java/com/zinzinc/borderwarp/world/ChunkImages.java
src/main/java/com/zinzinc/borderwarp/world/MirrorChunks.java
src/main/java/com/zinzinc/borderwarp/world/MovementFrames.java
src/main/java/com/zinzinc/borderwarp/world/VehicleMovementAccess.java
src/main/java/com/zinzinc/borderwarp/world/ViewOffset.java
src/main/java/com/zinzinc/borderwarp/world/WarpServer.java
src/main/java/com/zinzinc/borderwarp/world/WrapBounds.java
src/main/java/com/zinzinc/borderwarp/world/WrappedCollisionView.java
src/main/java/com/zinzinc/borderwarp/world/WrapRegionAccess.java
src/test/java/com/zinzinc/borderwarp/world/ViewOffsetTest.java
src/test/java/com/zinzinc/borderwarp/world/WrapBoundsTest.java
```
