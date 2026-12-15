# Shared Furniture and Object Fade

Different rendering representations of one object share opacity and progression. The current implementation uses pixel fade, not whole-object alpha blending.

## Behavior

Fully black rooms suppress furniture and loose items before normal opacity rules. Rigid models use the captured square. Sprite and pack shaders check the object root and visible surface. The attachment scan includes black rooms even when a wall stays intact. Paintings, newspaper clippings and notices receive separate hidden bindings so overlays do not hide their supporting wall. Visibility changes invalidate the attachment cache.

The same `IsoObject`'s body, overlay, attached parts, model-pack and sprite fallback representations, and standalone rigid-model submeshes consume one opacity advanced at capture time. More models or draws do not accelerate the transition, and standalone models do not recompute their own targets during drawing.

| Free-camera occlusion | Target opacity |
| --- | ---: |
| Same-room ordinary furniture blocks the player | 0.66 |
| Furniture from another room blocks the current room and `isCanSee` is true | 0.25 |
| Same, but `isCanSee` is false | 0 |
| No longer occluding | 1 |

Opacity levels follow native values, but the existing free-camera geometry predicate is not claimed to match native fixed-view selection. Doors, windows and nearby outdoor objects retain their existing target levels while sharing object transitions. Attached sprites belonging to structural walls retain wall clipping instead of fading the whole wall as furniture.

`ObjectOpacity` uses elapsed capture time: opacity falls by at most 1 per second, recovers indoors by at most 7 per second and outdoors by at most 3.5 per second. The relative recovery/fade rate is informed by native ordinary objects; absolute times are project parameters, not a claim about a particular native path. One interval is capped at 0.25 seconds to avoid a jump after long pauses.

## Implementation

- `OpeningFade.capture` caches geometry targets and associates representations needing whole-object fading with their owner; it keeps other representations of the same object so they change together.
- `ObjectFade.capture` runs on every `Interior.capture`, even when geometry is cached. It combines the strongest target per object and shares the resulting value across representations.
- Once a target disappears, previous source bindings remain until full opacity returns. Scene, player, or floor changes clear old state; published frame snapshots are not mutated by subsequent updates.
- `OpeningModels` reads snapshot opacity for all rigid submeshes. `OcclusionShaders` uses Viewpoint's `fadeNoise()` and `noise >= opacity` convention, without whole-object alpha blending.

Wall contours still switch directly and structural roof/upper-floor culling remains. Loose objects on counters do not yet inherit supporting-object opacity; special native transparency branches are not all covered.

## Validation

`scripts/test.ps1 -Suite Occlusion` exercises capture and consumption, including shared representations, cached progression, restoration, snapshots, reclamation, context isolation and frame rates; see [tests](../java/tests/README.md). Offline tests do not replace in-game acceptance. Countertop item inheritance, true native alpha blending and Iris-specific adaptation are outside the current shared-state contract.

---

# 家具与物体模型统一消隐

同一物体的不同绘制表示共享透明度与推进速度。当前使用像素消隐，不使用整物体透明混合通道。

## 当前行为

全黑房间内的家具与散落物品按所属格和表面位置隐藏，保留结构墙面和地板。即使墙面没有被切开，挂画、报纸和告示也会单独隐藏。房间可见性变化时重新计算墙饰。

同一个 `IsoObject` 的主体、overlay、attached parts、模型包和贴图回退表示，以及独立刚体模型子网格，读取一份捕获时推进的对象透明度。模型数量和绘制次数不会加快变化速度。独立模型不再在绘制时重新计算一套目标。

| 自由相机遮挡判定命中 | 目标不透明度 |
| --- | ---: |
| 同房普通家具遮挡角色 | 0.66 |
| 不同房家具遮挡当前房间，`isCanSee` 为真 | 0.25 |
| 不同房家具遮挡当前房间，`isCanSee` 为假 | 0 |
| 遮挡解除 | 1 |

使用原版透明度等级，但遮挡条件仍是既有自由相机几何判定，不能声称与原版固定视角筛选完全等价。门窗、室外附近物体等保留原有目标等级，接入同一对象过渡。与结构墙绑定的独立附属贴图继续使用其自身切墙规则，不把整个墙对象变成家具消隐。

`ObjectOpacity` 采用真实捕获时间：不透明度每秒最多降低 1；室内每秒最多恢复 7，室外每秒最多恢复 3.5。恢复/淡出比例参考原版普通对象，绝对秒数是本项目统一参数，不是声称原版某条路径的精确时长。单次时间间隔最多计 0.25 秒，避免长时间停顿后的一次性跳变。

## 实现

- `OpeningFade.capture` 仍缓存几何目标，给需要整体消隐的每个表示记录所属对象。保留同对象中不单独遮挡角色的其他表示，以便整个对象统一变化。
- `ObjectFade.capture` 在 `Interior.capture` 中每次运行；即使几何目标仍来自缓存，透明度也会推进。按对象合并最强目标，再让全部表示共享当前值。
- 目标消失后保留上一组源绑定，直至该对象恢复完全不透明后移除，避免退出遮挡时突然恢复。场景、玩家或楼层上下文切换会清掉旧状态，已发布帧快照不被后续推进修改。
- `OpeningModels` 只读取快照中的对象值，写给该对象的全部刚体子网格。
- `OcclusionShaders` 统一使用 Viewpoint 的 `fadeNoise()` 和 `noise >= opacity` 覆盖率约定，与刚体模型一致。没有引入整物体 alpha 混合。

墙体轮廓仍直接切换；屋顶、上层物体的结构性提前剔除仍保留。台面独立掉落物跟随支撑物透明度尚未新增，共享对象状态不包含这种跨对象关系。原版特殊透明分支尚未全部覆盖。

## 验证

`scripts/test.ps1 -Suite Occlusion` 执行实际对象透明度捕获与消费代码，覆盖不同表示共享状态、缓存命中继续推进、退出恢复、帧快照、回收、上下文隔离和帧率差异。见[测试说明](../java/tests/README.md)。

离线验证不替代游戏内观感验收。台面掉落物跟随支撑物透明度、原版真透明混合和 Iris 的专项适配不属于当前共享状态约定。
