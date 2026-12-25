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
| `StairView` | Tracks the viewed landing and floor during stair climbing; occlusion and vision consume that state. |
| `SearchShade`, `OldPoint_Forage.lua` | Capture search-mode settings from Lua and supply the overhead search effect to rendering. |
| OverheadGrass | 启动时依次加载 GrassStorage 和 GrassPass，不触发静态初始化。俯视各缩放级别的可见真实草都使用近景几何，按显存预算统一调整密度，仅在草叶可见边界外半格使用单三角形，草片沿用 VP 设置。 |
| Placement | Item drags intersect selected surfaces up to 1.5 storeys above ground. Building and furniture use floor aim. Stairs, slopes and active Fixes Pack 1.5 stable placement retain the GPU path. |
| `OverheadCompat`, `OldPoint_Furniture.lua`, `BloodFxCompat`, `NearVegetationCompat`, `VehicleArea` | Furniture cursor, add-on aiming compatibility, Blood FX ray, floor-blood centre and hidden-floor splat adaptation, Near Vegetation falling-leaf centre, and vehicle-use area outlines. |
| `VisionSystem`, `VisionShade`, `VisionFade`, `ZombieVisibility` | Vision capture, out-of-view shading, fading, and visibility. |
| `Interior`, `NativeRooms`, `NativeCutaway`, `OutdoorTargets`, `OutdoorCutaway`, `RoomWallOcclusion` | Coordinate capture and select indoor/outdoor spaces and candidate walls. |
| `CutawayProjection`, `WallTopology`, `WallContour` | Continuous projection, physical wall adjacency, and endpoint contours. |
| `OpeningFade`, `ObjectFade`, `ObjectOpacity` | Opening and object representations and shared opacity state. |
| `OcclusionSnapshot`, `OcclusionRules` | Shared CPU/GPU capture result; rule packing and reuse without OpenGL. |
| `OcclusionRendering`, `CutawayData`, `OcclusionShaders` | Drawing-thread binding, GPU upload and restoration, built-in and Iris shader transformation. |
| `TreeClearing`, `TreeCards` | Hide nearby overhead trees and reuse Viewpoint's target-outline pass for their silhouettes. |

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
- Orbit records the cursor before dragging, uses relative motion, and restores it within the window after Viewpoint releases capture and recenters. Horizontal input uses an 8 ms time constant and at most 0.006 radians of lag; release stops pursuit without inertia.
- Overhead tree outlines reuse Viewpoint `TargetOutline`. `mask` continues only when `loot.outline` is on (or `loot.groundOutline` in ground mode), opacity is above zero, and either `scene.targetMesh` is set or `ModelPass.draws().targeted` is true. `ModelPass.prepare` copies `scene.models` through `ModelBlend` before `drawOutlines`, so a later write to `scene.models.targeted` does not open the pass. OldPoint sets the blend copy while hidden trees exist and restores it when `mask` returns, after `ModelPass.targets`. With `scene.targetObject != -1`, `PackDraws.drawTarget` selects that object instead of the tree bitmask; folded cards still use the chunk mask. Iris composites the mask from `WorldRenderer.finish`; the built-in path composites it from `FrameEnd`.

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
| StairView | 跟踪楼梯上层落脚点和可见楼层，供遮挡和视野系统读取 |
| SearchShade / OldPoint_Forage.lua | 从 Lua 取得搜索模式参数，供俯视搜索效果渲染使用 |
| OverheadGrass | 启动时依次加载 GrassStorage 和 GrassPass，不触发静态初始化。俯视各缩放级别的可见真实草都使用近景几何，按显存预算统一调整密度，仅在草叶可见边界外半格使用单三角形，草片沿用 VP 设置。 |
| Placement | 物品拖放检测地面以上 1.5 层内的选定表面，建筑与家具对准地面。楼梯、坡面以及启用 Fixes Pack 1.5 放置稳定功能时沿用 GPU 拾取。 |
| OverheadCompat / OldPoint_Furniture.lua / BloodFxCompat / NearVegetationCompat / VehicleArea | 家具光标、附加模组瞄准、Blood FX 射线、地面血迹中心与隐藏楼层血迹、Near Vegetation 落叶中心、车辆可交互区域适配 |
| VisionSystem / VisionShade / VisionFade / ZombieVisibility | 游戏视野取样、视野外着色与可见性相关的淡化和表现 |
| Interior | 编排遮挡捕获，按 SceneData 保存结果，提供 CPU 遮挡查询 |
| NativeRooms / NativeCutaway | 从游戏房间和原版可见性状态选取目标空间 |
| OutdoorTargets / OutdoorCutaway / RoomWallOcclusion | 室内外目标、建筑与墙体候选选择 |
| CutawayProjection / WallTopology / WallContour | 连续投影、实体邻墙捕获和墙体端点轮廓 |
| OpeningFade / ObjectFade / ObjectOpacity | 开口及物体表示捕获、按对象共享的透明度状态 |
| OcclusionSnapshot | CPU 查询和 GPU 打包共同消费的遮挡结果 |
| OcclusionRules | 将快照打包为规则表，比较内容并复用结果，不调用 OpenGL |
| OcclusionRendering / CutawayData | 绘制线程的快照绑定、uniform 和 GPU 缓冲上传与恢复 |
| OcclusionShaders | 内置与 Iris 着色器文本转换 |
| TreeClearing / TreeCards | 隐藏俯视附近的树，并复用 Viewpoint 的目标轮廓通道绘制其剪影 |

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
- 俯视树轮廓复用 Viewpoint 的 `TargetOutline`。`mask` 仅在 `loot.outline` 开启（地面模式用 `loot.groundOutline`）、不透明度大于 0，且 `scene.targetMesh` 非空或 `ModelPass.draws().targeted` 为真时继续。`ModelPass.prepare` 在 `drawOutlines` 之前经 `ModelBlend` 复制 `scene.models`，之后写 `scene.models.targeted` 打不开该通道。有隐藏树时 OldPoint 设置这份插值副本，并在 `mask` 返回、`ModelPass.targets` 之后恢复。`scene.targetObject != -1` 时 `PackDraws.drawTarget` 选择该物体而不是树的 bitmask；折叠卡片仍按 chunk mask 绘制。Iris 在 `WorldRenderer.finish` 合成遮罩，内置路径在 `FrameEnd` 合成。

## 房间可见性与墙体代理

单机开启隐藏未探索房间时，RoomMemory 在角色 ModData 中保存 UUID，按角色和地图 Cell 分组，在可见性更新时将已探索房间写入 Global ModData。关闭选项保留历史。联机客户端仅使用会话内记忆。步行时通过快捷键从俯视返回第一或第三人称，镜头跟随角色当前朝向并回到水平。

- 修改房间可见性时，必须同时处理地形、开口和物体渲染通道，并在发布前进游戏检查未见房间及其转为可见的过程。仅压暗地形可能使门和模型仍显示在黑墙前。
- 原始 `ChunkMeshData` 和原生缓冲区是借用资源，不得修改或释放。仅通过 Viewpoint 的渲染线程回收队列释放自有替换网格；限制 CPU/GPU 缓存容量，源几何不完整时保留上一次遮挡结果。

## 相机输入

拖动前记录光标位置，旋转使用相对位移；Viewpoint 解除捕获并回中后恢复原位置，坐标限制在窗口内。水平输入采用 8 毫秒时间常数的插值，最大角度滞后为 0.006 弧度。松开后停止追赶目标，不增加松手惯性。绘制阶段只消费捕获结果。

## 验证

构建与分组测试入口见[开发命令](../scripts/README.md)，行为覆盖与限制见[测试说明](../java/tests/README.md)。离线测试不替代实际 GPU、完整注入链和游戏画面验证。
