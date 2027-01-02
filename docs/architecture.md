# Architecture

OldPoint extends Viewpoint with an overhead camera, aiming and interaction adaptation, and building and object occlusion. Game and Viewpoint types come from external dependencies. Lua input, events, and UI live in [`42/media/lua/client/`](../42/media/lua/client/); Java production code is in one [`oldpoint.viewpoint`](../java/src/oldpoint/viewpoint/) package. The following are responsibilities, not separate packages or build modules.

| Module | Responsibility |
| --- | --- |
| `Bridge` | Exposes `OldPointBridge` to Lua and hosts camera, input, drawing, and shader hooks. |
| `OldPoint_Options.lua`, `SettingsMirror` | PZAPI.ModOptions owns configuration. SettingsSync stops Viewpoint menu registration and polling after a linkage or runtime failure until restart. Other callbacks remain active. |
| `CameraController`, `ViewpointCameraAdapter` | Mode transitions and remembered orientation; reflective access to Viewpoint camera internals. |
| `OrbitInput`, `ResetMotion`, `Zoom`, `Layout` | Orbit input, cursor restoration, transitions, zoom and geometry. |
| `ProjectionDepth`, `TiltShift` | Scene depth parameters and tilt-shift post-processing. |
| `CameraCapture`, `CameraDrawing` | Publish camera snapshots per Frame; bind and read them on the drawing thread. |
| `CameraBlend` | Capture the player anchor and destination mode per frame. On return from VP's `SceneDrawer.moved(long, boolean)`, blend the final eye, direction and projection unless VP owns a view move. |
| `Pointer`, `MouseInteraction`, `WorldContext` | Screen-to-world picking and mouse/context-menu interaction. |
| `GamepadAim`, `GamepadCursorMotion`, `HeldControllerAim`, `BallisticsAim` | Controller cursor, held aim, and ballistic aiming. |
| `ControllerCameraControl`, `ControllerItemMenu`, `ControllerLootGroup` | Controller camera panel, item menu, and same-square groups; Lua supplies panel and menu behavior. |
| `ControllerLootNavigation`, `BackpackPanel`, `OldPoint_ControllerBackpack.lua` | Controller navigation across loot and backpack panels, with Lua inventory actions. |
| `StairView`, `StairOcclusion` | Tracks the viewed landing and floor during stair climbing. Tests same-level treads for upper-body occlusion, including outdoor stairs. |
| `SearchShade`, `OldPoint_Forage.lua` | Capture search-mode settings from Lua and supply the overhead search effect to rendering. |
| `OverheadGrass` | Load GrassStorage before GrassPass without static initialization. Visible blades use near geometry at every overhead zoom. Cards follow VP settings. |
| Placement | Item drags intersect selected surfaces up to 1.5 storeys above ground. Building and furniture use floor aim. Stairs, slopes and active Fixes Pack 1.5 stable placement retain the GPU path. |
| `OverheadCompat`, `OldPoint_Furniture.lua`, `BloodFxCompat`, `NearVegetationCompat`, `VehicleArea` | Furniture cursor, add-on aiming compatibility, Blood FX ray, floor-blood centre and hidden-floor splat adaptation, Near Vegetation falling-leaf centre, and vehicle-use area outlines. |
| `VisionSystem`, `VisionShade`, `VisionFade`, `ZombieVisibility` | Vision capture, out-of-view shading, fading, and visibility. |
| `Interior`, `NativeRooms`, `NativeCutaway`, `OutdoorTargets`, `OutdoorCutaway`, `RoomWallOcclusion` | Coordinate capture and select indoor/outdoor spaces and candidate walls. |
| `CutawayProjection`, `WallTopology`, `WallContour` | Continuous projection, physical wall adjacency, and endpoint contours. |
| `OpeningFade`, `ObjectFade`, `ObjectOpacity`, `SwitchIndicator` | Opening and object representations and shared opacity state, including native switch indicators for compatible models. |
| `OcclusionSnapshot`, `OcclusionRules` | Shared CPU/GPU capture result; rule packing and reuse without OpenGL. |
| `OcclusionRendering`, `CutawayData`, `OcclusionShaders` | Drawing-thread binding, GPU upload and restoration, built-in and Iris shader transformation. |
| `TileVisibility`, `TileMeshBounds` | Bound ordinary tile batches before VP frees the vertex buffer. Check them against the current surface or sun projection during collection. |
| `TreeClearing`, `TreeCards`, `TreeOutline` | Select solid trunks, tree outlines or trunk outlines in overhead view and render the edges independently of loot. |

```text
Lua → OldPointBridge → settings, camera, aiming, interaction
game / Viewpoint → ZombieBuddy hook → public bridge → implementation
capture hook → CameraCapture → camera snapshot
                             → Interior → OcclusionSnapshot
draw hook → CameraDrawing / OcclusionRendering → OcclusionRules → CutawayData
shader hook → OcclusionShaders
```

`@Patch` methods also occur outside `Bridge`; search the entire Java package for the target class and method. ZombieBuddy inlines advice into foreign packages: advice must call public methods on public classes, with private state access kept behind those bridges. Run real inlining tests after moving hooks or changing visibility. Viewpoint owns `View.enabled`, `View.thirdPerson`, and Look state: a `cycleView` request is not confirmation of activation. FreeCam temporarily suspends overhead queries without necessarily exiting the mode.

### Capture and Drawing Invariants

- Camera snapshots are keyed by Frame, occlusion snapshots by SceneData; their lifetimes are separate. Publish the camera snapshot before occlusion capture.
- Manual and automatic mode changes share a render-thread transition (250 ms between first and third person, 450 ms with overhead). Changes during a blend restart from the displayed pose. VP free views bypass this hook. Overhead near clipping follows the boom until normal depth is safe. Picking, visibility and player controls switch immediately to the destination mode. Check alignment, clipping and model visibility in game.
- Drawing reads captured state without advancing orbit or opacity. Ordinary views and `frame.onCamera` overwrite stale overhead markers on reused frames.
- Bind a thread-local snapshot at draw start and release it at end; continue necessary cleanup even if an intermediate cleanup fails, then propagate the exception.
- Snapshot origin, player, direction, and eye use Viewpoint rendering axes; rectangles, wall positions, and floor use game coordinates. Captured lists and tree arrays are owned by capture and treated as read-only by consumers, not fully copied each frame.
- Packed rules hold at most 32 upper regions and 128 wall rules; identical contents reuse the packed result.
- Packed roof masks reuse the interior uniform only after OldPoint uploads it for the same scene, program and draw thread. Unknown provenance uses the native read; sampled disagreement restores native reads for the session. Iris shadow uploads zero, preserving shadow casters.
- Tree masks are copied on change. The wall and roof index survives tree fades. New snapshots refresh shader constants even when the packed buffer is reused. Dynamic switches and texture bindings are applied on each use.
- Roof trim uses the ready tile mesh's local X/Z bounds relative to the square centre. Indoor scans keep the 12-tile neighbourhood, selected regions with a one-tile border and second-ring anchors whose actual mesh reaches into the region. A multi-frame scan uses its starting tile throughout. Generated roofs also retain their conservative coverage. For tile roofs and openings, the rule buffer stores the same four unsigned 16-bit texture coordinates as Viewpoint's mesh and far shell. The shader checks the atlas page, these coordinates and the spatial bounds. Packed models still use model identity and root position.
- Roof scans collect native free fascia via `isFascia()` and `getFasciaAttachedSquare()`. Shop trim uses explicit support directions for the green and red high strips. Outdoors the upper square must match the selected owner. Trim attached to another solid wall stays in place.
- For known accents and shop trim, `RoofEdges` inspects the main sprite, overlays and attached parts. It uses VP's object binding for the main model and sprite bindings for parts. The model index and root can be recorded before upload completes. If no tile mesh is ready, hanging trim uses an atlas-matched band near ceiling height. The capture log's `packed trim` counts model rules in that snapshot.
- `RoofAccents` maps 91 stock accents to candidate supports. The 12 hanging pieces look one storey up. Other pieces check the same level. `RoofEdges` checks the selected support per object, retaining the original tile or model root for drawing. A slope-only scan bounds the search to the selected rectangles with a one-tile border for trim. Packed roof bodies need no border for this selection.
- `RoofSelection` derives the scan ceiling from the selected buildings’ highest room plus one level. Tile art and packed models keep the last compatible completed results while scans run. An owner or region change drops stale entries. An ambiguous shared edge may wait for the next completed scan.
- The room shading pass rejects samples outside the combined bounds of shaded rooms. Object lighting reuses the face result within the same fragment and checks the object root separately.
- `NearShadow` allows one intermediate on-foot draw to use the previous near sun map for up to 16.67 ms on built-in packs at 4096 or higher. Reuse requires the same captured view, renderer, pack generation, valid map, scene time, mesh count, origin, terrain lift and sun parameters. Camera cuts and snow disable reuse. Dynamic shadow poses may trail interpolated models for one draw. VP still schedules the other cascades and local lights. See [performance diagnostics](performance-diagnostics.md) for counters and the bypass.
- Opening lookup has no buckets when empty. Otherwise the vertex shader rejects positions outside the combined tile bounds and model roots before it hashes identities. The two-argument Meshes.bindPage hook tracks the single page at unit 0 and far-shell pages at units 64–71 independently. Shell lookup uses the draw slot and skips baked floors and billboards. Far-shell room shading multiplies the resolved albedo fed to wetGround.
- With a built-in VP shader pack, OldPoint measures ordinary tile bounds once at upload, including chunks retained across camera switches. Only overhead surface and translucent draws test ordinary tile batches against the camera side planes. Layered sun shadows use the current light matrix for each static and extra draw. Bounds include terrain lift and standing-root slope. Unmeasured or unsupported geometry still draws. This leaves VP's mesh flags, plant batches, packed models, draw plans and shadow cache intact. Use `-Doldpoint.nativeTileDraws=true` to bypass measurement and culling. The log counts skipped and checked batches separately for surfaces and sun shadows, plus the number of upload scans and their total and maximum durations in microseconds.
- During overhead play, VP still updates room topology. Only a published overhead snapshot for the current scene bypasses the door scan and portal job, even when the room list is empty. A physical camera uses VP selection and clears the current capture without dropping other scenes still drawing. VP's door statistics can retain the last native reading until normal view resumes. Building obstruction checks reuse the current camera and project individual rooms only when the building overlaps the player.
- Outside-view shading samples 4 × 4 blocks of the 64 × 64 grid that can affect the cone, feather, close range or bilinear neighbours. Reuse requires the same cell, player index, tile, floor and valid native lighting tick, with a 50 ms upper bound. Turning adds missing blocks without changing a published mask or extending its deadline. The overlay cache has no role in zombie visibility.
- Grass bounds include terrain relief. The half-tile fringe outside the view reserves at most 1/128 of VP's blade capacity. The JVM option `-Doldpoint.nativeGrass=true` bypasses both OldPoint grass shader edits and draw overrides for diagnosis. This restores VP distance scaling and bypasses basement grass suppression.
- The player mask uses VP's `lib/model_textures.glsl` sampler selection. Every ten seconds of overhead sampling, `CaptureCost` reports mean and peak tree and vision capture times and a summary from VP's latest completed report when available. The GPU detail suffix uses VP’s per-frame world, model, composite, anti-aliasing and glass measurements. With upscaling enabled, the taa slot can include the upscaler. These are parts of the stage totals.
- Orbit records the cursor before dragging, uses relative motion, and restores it within the window after Viewpoint releases capture and recenters. Horizontal input uses an 8 ms time constant and at most 0.006 radians of lag; release stops pursuit without inertia.
- On foot `TreeClearing` tests the direction to the camera, view pitch and approximate height by `IsoTree` size. On the player's floor within the configured radius, an unobstructed tree keeps its solid trunk. Trees between the camera and character can show a whole-tree outline up to twice the radius. Within half the radius, capped at five tiles, both paths show only a trunk outline. Aiming adds a clearance around the aim point. Vehicles retain a circle and a strip along the road. Radius zero disables clearing. Below 100% transparency, affected surfaces retain a dithered fill and skip outlines.
- A tree on a lower floor keeps a solid trunk when its crown reaches the player's level and it is nearby or could block the view. The near radius is capped at nine tiles. More distant crowns must pass the camera projection test within twice the radius. Only roots at or above ground within four floors below the player are considered.
- The grid stores one plane per root floor and grows only as needed. Fades follow each root across stair transitions. Each tree texel contains the whole-tree fade, model index plus one (zero for cards), crown fade and estimated height. The scene and mask use the same root-relative height and radius cut on folded cards and bound models. This approximates the original trunk artwork. After `TargetOutline.mask`, visible uploaded chunks with fully faded trees render into a separate output-sized R8 mask with fixed wind time. Scene depth excludes hidden fragments, with jitter compensation on the built-in path and the Iris projection for Iris. `ModelPass.endFrame` composites a dark four-neighbour inner edge before the player outline. Leaf gaps remain visible. The tree pass leaves loot settings, targets and blur buffers alone.
- In overhead air and volume shaders, VP 0.1.7.2 room lights are identified by their half-tile grid position and height of 2.1 scene units above the indoor floor. The halo decision is independent of depth samples from faded surfaces. The rule can also suppress a physical fixture matching the same coordinates. Surface illumination is unchanged.
- In the Default and Somber packs, both overhead mist passes use the captured player position for the room and storey test. They still integrate mist from each ray’s intersection with the player plane. Using that intersection for the room test would let a single floor switch storeys across a screen row. Other camera modes keep Viewpoint’s eye position.

### Room Visibility and Wall Proxies

When hiding unvisited rooms in single player, RoomMemory stores a UUID in player mod data and records seen rooms by cell in per-character Global ModData during visibility updates. Disabling the option retains saved history. Multiplayer clients use session memory only. Returning directly from overhead to first or third person on foot follows the character and levels the camera.

- Room-visibility changes must handle terrain, opening, and object passes together. Check an unseen room and its transition to visible in game before release. Terrain-only darkening can leave doors and models visible against black walls.
- Treat original `ChunkMeshData` and its native buffers as borrowed: do not modify or free them. Retire only owned replacements through Viewpoint's render-thread retirement queue, keep CPU/GPU caches bounded, and retain the previous cutaway while source geometry is incomplete.

See [wall cutaway](continuous-cutaway-projection.md), [object fade](object-fade.md), [development commands](../scripts/README.md), and [test coverage](../java/tests/README.md). Offline tests do not replace GPU, complete injection-chain, or in-game visual validation.

---

# 架构

OldPoint 为 Viewpoint 增加俯视相机、瞄准与交互适配，以及建筑和物体遮挡处理。游戏与 Viewpoint 类型由外部依赖提供。

输入、游戏事件与界面脚本位于 [`42/media/lua/client/`](../42/media/lua/client/)。Java 产品源码集中于 [`oldpoint.viewpoint`](../java/src/oldpoint/viewpoint/) 包；下表按职责分类，不代表已有独立包或构建模块。

## 模块职责

| 模块 | 职责 |
| --- | --- |
| Bridge | 稳定的 `OldPointBridge` Lua 入口，以及相机、输入、绘制和着色器 Hook |
| OldPoint_Options.lua / SettingsMirror | 游戏模组设置、Viewpoint 设置页镜像与变更同步 |
| CameraController | 相机模式、异步进入请求、返回视角、保存朝向和旋转协调 |
| ViewpointCameraAdapter | Viewpoint 私有方法与字段的反射绑定和调用 |
| OrbitInput / ResetMotion | 拖动输入、光标恢复和旋转过渡 |
| Zoom / Layout / ProjectionDepth / TiltShift | 缩放与几何换算、场景深度参数及移轴后处理 |
| CameraCapture | 捕获相机几何，按 Frame 发布相机快照 |
| CameraDrawing | 绘制线程绑定快照，提供相机位置、方向和居中矩阵 |
| Pointer / MouseInteraction / WorldContext | 屏幕到世界的拾取与鼠标交互、右键菜单目标 |
| GamepadAim / GamepadCursorMotion / HeldControllerAim / BallisticsAim | 手柄准星运动、持续瞄准与弹道瞄准适配 |
| ControllerCameraControl / ControllerItemMenu / ControllerLootGroup | 手柄相机面板、物品菜单和同格候选归组；Lua 负责面板及菜单行为 |
| ControllerLootNavigation / BackpackPanel / OldPoint_ControllerBackpack.lua | 手柄操作拾取和背包面板，Lua 执行物品栏动作 |
| StairView / StairOcclusion | 跟踪楼梯上层落脚点和可见楼层，并检测室内外同层踏板是否遮挡上半身 |
| SearchShade / OldPoint_Forage.lua | 从 Lua 取得搜索模式参数，供俯视搜索效果渲染使用 |
| OverheadGrass | 启动时依次加载 GrassStorage 和 GrassPass，不触发静态初始化。俯视各缩放级别的可见真实草都使用近景几何，按显存预算统一调整密度，仅在草叶可见边界外半格使用单三角形，草片沿用 VP 设置。 |
| Placement | 物品拖放检测地面以上 1.5 层内的选定表面，建筑与家具对准地面。楼梯、坡面以及启用 Fixes Pack 1.5 放置稳定功能时沿用 GPU 拾取。 |
| OverheadCompat / OldPoint_Furniture.lua / BloodFxCompat / NearVegetationCompat / VehicleArea | 家具光标、附加模组瞄准、Blood FX 射线、地面血迹中心与隐藏楼层血迹、Near Vegetation 落叶中心、车辆可交互区域适配 |
| VisionSystem / VisionShade / VisionFade / ZombieVisibility | 游戏视野取样、视野外着色与可见性相关的淡化和表现 |
| Interior | 编排遮挡捕获，按 SceneData 保存结果，提供 CPU 遮挡查询 |
| NativeRooms / NativeCutaway | 从游戏房间和原版可见性状态选取目标空间 |
| OutdoorTargets / OutdoorCutaway / RoomWallOcclusion | 室内外目标、建筑与墙体候选选择 |
| CutawayProjection / WallTopology / WallContour | 连续投影、实体邻墙捕获和墙体端点轮廓 |
| OpeningFade / ObjectFade / ObjectOpacity / SwitchIndicator | 开口及物体表示捕获、按对象共享的透明度状态及兼容模型上的原版开关指示灯 |
| OcclusionSnapshot | CPU 查询和 GPU 打包共同消费的遮挡结果 |
| OcclusionRules | 将快照打包为规则表，比较内容并复用结果，不调用 OpenGL |
| OcclusionRendering / CutawayData | 绘制线程的快照绑定、uniform 和 GPU 缓冲上传与恢复 |
| TileVisibility / TileMeshBounds | 在 VP 释放顶点缓冲之前记录普通地块批次的边界，收集绘制命令时按相机或太阳投影判断可见范围 |
| OcclusionShaders | 内置与 Iris 着色器文本转换 |
| TreeClearing / TreeCards / TreeOutline | 俯视下选择实体树干、整树轮廓或树干轮廓，单独绘制树木细边 |

墙体规则见[墙体遮挡](continuous-cutaway-projection.md)，物体透明度见[对象消隐](object-fade.md)。测试目录中的 `NativeWallContour` 用于原版参考对照，不进入产品 JAR。

## 调用方向

```text
Lua → OldPointBridge → 设置、相机控制、瞄准与交互
游戏 / Viewpoint 方法 → ZombieBuddy Hook → 公开入口 → 包内实现
捕获 Hook → CameraCapture → 相机快照
                         → Interior → OcclusionSnapshot
绘制 Hook → CameraDrawing / OcclusionRendering → OcclusionRules → CutawayData
着色器 Hook → OcclusionShaders
```

普通业务代码直接调用内部模块。`@Patch` 不只在 `Bridge` 中，也分布在 `ProjectionDepth`、`VisionSystem`、`ControllerLootGroup` 等模块；查找某个外部挂接点时，在整个 Java 包内搜索目标类和方法。`@Patch` 方法体会被 ZombieBuddy 内联到游戏或 Viewpoint 的外部包中，必须调用 public 类上的 public 方法；包内可见的控制与绘制逻辑通过公开入口访问。移动 Hook 或修改可见性时，需要执行真实内联测试。

Viewpoint 拥有实际的 `View.enabled`、`View.thirdPerson` 和 Look 状态。发出 `cycleView` 请求不等于启用成功，由切换回调确认；FreeCam 暂时使俯视查询失效，不等同于退出模式。

## 捕获与绘制约定

- 相机快照按 Frame 保存，遮挡快照按 SceneData 保存，不合并两者的生命周期。
- 相机快照在遮挡捕获之前发布。绘制只读取已捕获状态，不推进旋转或物体透明度。
- 普通视角和 `frame.onCamera` 路径覆盖旧的俯视标记，避免帧复用残留。
- 绘制开始绑定线程快照，结束时释放；中途清理失败仍继续执行必要的后续清理，并传播异常。
- `OcclusionSnapshot` 的 origin、player、direction、eye 使用 Viewpoint 渲染轴；矩形、墙体位置和 floor 使用游戏坐标。
- 捕获端拥有快照列表和树网格数组；消费端按只读约定使用，不在每帧做全量深拷贝。
- 规则表最多容纳 32 个上层区域和 128 条墙规则。内容相同时复用打包结果。
- 树木遮罩仅在内容变化时复制。树木渐变可复用墙体和屋顶空间索引。即使复用缓冲区，新快照也会更新着色器常量，每次使用仍应用动态开关和纹理绑定。
- 屋檐以格子中心为原点，按已加载网格的局部 X/Z 范围定位。室内分帧扫描始终以起始格为中心，保留周围 12 格、选区及其一格边缘，还有锚点位于第二圈且网格实际伸入选区的屋檐。生成屋顶额外保留保守覆盖范围。屋檐和门窗图块的规则缓冲使用与 Viewpoint 近景和远景网格一致的四个 16 位无符号纹理坐标。着色器同时核对图集页、纹理坐标和空间范围。模型包仍按模型编号和根位置匹配。
- 屋顶扫描通过原版 `isFascia()` 和 `getFasciaAttachedSquare()` 识别本层悬空檐板。商铺红绿高位檐条按图块方向检查上层屋面。室外还需核对上层格子的建筑归属，另有实体墙支撑的饰条保留。
- `RoofEdges` 对已知檐边和商铺檐条同时检查主图块、覆盖图和附属图块。主模型使用 VP 的物件绑定，附属模型按自身图块绑定。模型上传完成前即可记录编号和根坐标。图块网格未就绪时，下挂件按图集纹理与接近层顶的高度范围匹配。采集日志中的 `packed trim` 表示该快照的檐边模型规则数。
- `RoofAccents` 为原版两套 91 个檐边图块标记可能的支撑位置。12 个下挂件检查上一层，其余检查同层。`RoofEdges` 逐件核对所选屋面，保留图块或模型原坐标。只切坡面时，扫描限制在选区外接矩形，檐边额外保留一格，屋面模型无需扩边。
- 内置光影的阴影分辨率达到 4096 时，`NearShadow` 允许徒步俯视下的一次中间绘制复用近景太阳阴影，最长 16.67 毫秒。要求采集快照、渲染器、光影版本、场景时间、网格数、原点、地形抬升和太阳参数一致，且阴影贴图有效。切镜和积雪时恢复原生更新。动态物体的阴影可能比插值动作晚一次绘制。中远景和本地光源仍由 VP 调度。计数和回退开关见[性能诊断](performance-diagnostics.md)。
- 屋顶扫描到所选建筑最高房间的上一层。`RoofSelection` 让图块和模型在分帧扫描期间保留上次已完成且仍适用的遮挡。选区或归属变化会移除过期条目，归属不清的共用屋檐可能需要等新扫描完成。
- 房间明暗判定先排除位于所有遮暗房间总边界之外的采样。同一片元复用物体可见面的亮度，物体根部仍独立判断。
- 没有门窗规则时省略查找表。有规则时，顶点着色器先检查图块范围和模型根位置的总包围盒，再查找具体身份。Meshes.bindPage 的双参数重载分别跟踪单页单元 0 和远景单元 64 至 71。远景按绘制槽位匹配图集，跳过烘焙地面和树木看板。远景房间明暗作用于传给 wetGround 的最终底色。
- 使用 VP 内置着色包时，普通地块在上传时测量一次边界，切换视角可以沿用。仅在俯视时，普通地块的不透明和透明通道按相机视锥侧面检查。太阳分层阴影对静态和额外批次各自使用当次光源矩阵。范围包含地形起伏和直立物根部斜坡。无法测量或不支持的几何仍然绘制。保留 VP 的网格标志、植物、模型包、绘制计划和阴影缓存。可用 `-Doldpoint.nativeTileDraws=true` 跳过测量和裁剪。日志分别记录画面和太阳阴影跳过及检查的批次数，以及上传扫描次数、总耗时和单次最大耗时（微秒）。
- 俯视时保留 VP 房间拓扑更新。只有当前场景已发布俯视快照时才跳过门窗遍历和连通性选择任务，房间列表为空也适用。外部摄像机沿用 VP 的房间选择，清除当前捕获的遮挡状态，保留其他正在绘制的场景。VP 的门窗统计可能保持上一次原生读数，切回普通视角后恢复。建筑遮挡判断复用当前相机，整栋楼的投影与角色相交后才逐间投影。
- 开启视野外着色且强度大于零时，按 4 × 4 分块采集 64 × 64 可见网格，覆盖视锥、边缘羽化、近身范围和插值邻格。同一世界单元、玩家编号、格子、楼层和有效原生光照更新计数下，最多复用 50 毫秒。转向时补采缺失的分块，保留旧帧数据和原过期时间。僵尸可见性判定独立运行。
- 俯视真实草按地形起伏保守裁剪。屏外半格低模带最多预留 1/128 容量。诊断时可在启动前增加 JVM 参数 `-Doldpoint.nativeGrass=true`，跳过两处草地着色器修改和绘制干预，恢复 VP 距离分级，同时跳过地下室草地隐藏逻辑。
- 人物轮廓遮罩使用 VP 的 `lib/model_textures.glsl` 选择采样器。俯视采集期间，`CaptureCost` 每十秒输出树木和视野采集耗时的均值与峰值，并在可用时附上 VP 最近一次报告的摘要。GPU 明细取自 VP 已完成的世界、模型、合成、抗锯齿及玻璃分项计时。启用超分时 taa 项可包含超分耗时，各分项已计入对应阶段总耗时。
- 徒步时，`TreeClearing` 结合树与镜头的相对方向、俯角和 `IsoTree` 尺寸估算遮挡。在设置的半径内，同层未挡人的树保留实体树干。挡住人物的树先显示整树轮廓，最远可达两倍半径。进入半径的一半以内（上限五格）后，两种情况都只显示树干轮廓。瞄准时额外处理瞄准点附近，驾驶时沿用车身周围和行驶方向的范围。半径为零时关闭。透明度低于 100% 时保留半透明效果，跳过描边。
- 楼下的树只有在树冠高过玩家脚下且距离近或可能挡住视线时，才会削去树冠，保留实体树干。近距离取设置半径与九格中的较小值。更远的树需在两倍半径内并通过相机投影测试。最多向下检查四层，止于地面。
- 树木网格按树根所在楼层分层，按需扩展。上下楼时，同一树根沿用原来的渐变进度。每格树木数据依次存放整树淡出量、模型编号加一（卡片为零）、树冠淡出量和估算树高。场景与遮罩按相对树根的高度和半径裁剪折叠卡片及已绑定的模型，近似原版树干。`TargetOutline.mask` 返回后，仅对有完全淡出树木且已上传的可见区块绘制独立的 R8 遮罩。遮罩使用输出分辨率并固定风摆时间，按场景深度剔除被挡部分。内置渲染补偿投影抖动，Iris 使用自身投影。`ModelPass.endFrame` 在人物轮廓前合成四邻域深色内边，保留叶片缝隙。树木绘制与拾取设置、拾取目标及模糊缓冲相互独立。
- 俯视时，空气散射和体积光通道按 VP 0.1.7.2 的半格坐标及距室内地面 2.1 场景单位的高度识别房间灯。光晕判断不依赖淡出物体的深度采样。位置和高度完全重合的实体灯也可能被抑制光晕。表面照明逻辑不变。
- Default 和 Somber 的两处俯视地雾计算都按捕获的人物位置判断室内外和楼层。雾量仍从各条视线与人物所在平面的交点开始计算。若用交点判断楼层，同一块地板可能在屏幕某一行突然跨层。其他视角沿用 Viewpoint 的相机位置。

## 房间可见性与墙体代理

单机开启隐藏未探索房间时，RoomMemory 在角色 ModData 中保存 UUID，按角色和地图 Cell 分组，在可见性更新时将已探索房间写入 Global ModData。关闭选项保留历史。联机客户端仅使用会话内记忆。步行时通过快捷键从俯视返回第一或第三人称，镜头跟随角色当前朝向并回到水平。

- 修改房间可见性时，必须同时处理地形、开口和物体渲染通道，并在发布前进游戏检查未见房间及其转为可见的过程。仅压暗地形可能使门和模型仍显示在黑墙前。
- 原始 `ChunkMeshData` 和原生缓冲区是借用资源，不得修改或释放。仅通过 Viewpoint 的渲染线程回收队列释放自有替换网格；限制 CPU/GPU 缓存容量，源几何不完整时保留上一次遮挡结果。

## 相机输入

拖动前记录光标位置，旋转使用相对位移；Viewpoint 解除捕获并回中后恢复原位置，坐标限制在窗口内。水平输入采用 8 毫秒时间常数的插值，最大角度滞后为 0.006 弧度。松开后停止追赶目标，不增加松手惯性。绘制阶段只消费捕获结果。

## 验证

构建与分组测试入口见[开发命令](../scripts/README.md)，行为覆盖与限制见[测试说明](../java/tests/README.md)。离线测试不替代实际 GPU、完整注入链和游戏画面验证。
