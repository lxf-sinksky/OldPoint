# Overhead Depth Range

The overhead near plane changes from Viewpoint's default `0.05` to `2.0` world units. Changing depth coefficients does not change camera distance, the 15° FOV or aspect ratio; normal Viewpoint views are unaffected. The intent is improved depth resolution for distant adjacent surfaces, not a claim that in-game flicker is fixed.

The overhead far plane starts at `400` and extends, with a margin, only when the top edge of the view reaches the ground beyond that range; it is capped at `2000` near the horizon. Iris retains its own scene far-plane calculation. Entering overhead marks `cameraCut` so Viewpoint resets temporal history.

`ProjectionDepth` tracks capture-to-render scene state. `CameraCapture` updates depth coefficients before picking snapshots; Viewpoint derives view-projection, inverse and TAA history matrices from that projection. Updated inputs are:

- `FrameContext.camera` and `PackStages.uniforms`: overhead near and far in `uCamera`.
- `IrisUniforms.matrices`: Iris main-scene projection before inverse and history calculations.
- `IrisUniforms.camera`: Iris `near` uniform.
- `VendorInputs.describe`: upscaler near and far metadata, matching the depth written with `uCamera`; other supplied matrices, FOV and reset state remain intact.

Iris retains its original scene-far formula, including its free-camera extra distance. Shadow and separate distant-view projections do not change near plane; geometry, decal ordering and `pulled()` offsets are unchanged.

Tests cover actual JOML projection and inverse reconstruction, unchanged horizontal/vertical projection coefficients, approximately 40× ideal depth separation, Iris/upscaler metadata, normal-scene isolation and advice inlining into five Viewpoint methods. These do not start OpenGL or replace in-game acceptance. Check distant walls and manholes, right-click picking, fog, TAA and shader packs in game. Geometry within `2.0` world units of the camera can be clipped, especially when very close or inside walls.

---

# 俯视模式深度范围

OldPoint 俯视模式的近裁面从 Viewpoint 默认的 `0.05` 改为 `2.0` 世界单位。
相机距离、15° FOV 和宽高比不受深度系数修改影响；普通 Viewpoint 视角不启用此调整。
目的是增加远处相邻表面的深度分辨能力，尚不能据此宣布游戏内闪烁已修复。

俯视远裁面基准为 `400`。仅当视野上缘与地面的交点需要更深的范围时才延伸，并留出余量；接近地平线时取上限 `2000`。Iris 主场景仍采用自己的远裁面计算。
捕获场景进入俯视模式时标记 cameraCut，交由 Viewpoint 重置时间历史。

`ProjectionDepth` 管理捕获帧到渲染帧的场景标记，使用捕获结果而非实时相机开关。
`CameraCapture` 在拾取快照之前更新投影的两个深度系数；Viewpoint 后续生成的视图投影、
逆矩阵和 TAA 历史矩阵从这一投影派生。

以下入口同步各自需要的深度参数：

- `FrameContext.camera`：内置效果的 `uCamera` 使用当前俯视近、远裁面。
- `PackStages.uniforms`：Viewpoint 光影阶段的 `uCamera` 使用当前俯视近、远裁面。
- `IrisUniforms.matrices`：Iris 主场景投影，在计算逆矩阵及保存历史之前更新。
- `IrisUniforms.camera`：Iris `near` uniform。
- `VendorInputs.describe`：超分辨率输入的 near 和 far 元数据，与按 `uCamera` 写入的深度一致；保留原有矩阵、FOV 和重置状态。

Iris 主场景远裁面继续采用其原公式，包括自由相机的额外距离。
阴影投影及独立远景投影不改近裁面。
不修改几何、贴花层级或 `pulled()` 的表面偏移公式。

验证包含真实 JOML 投影及逆投影、横纵投影系数保持不变、约四十倍的理想深度间隔、
Iris/超分辨率元数据、复用及独立普通场景隔离，以及五个实际 Viewpoint 方法的 advice 内联。
相机和遮挡的现有测试也应通过。
这些检查不启动 OpenGL，也不代替游戏场景的端到端验证。

游戏内重点检查：远处墙面与井盖是否改善，右键拾取、雾效、TAA 和光影是否正常。
距离相机不足 `2.0` 世界单位的几何会被近裁面裁掉；极近距离或穿墙视角需要留意这一变化。
