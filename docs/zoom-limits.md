# Closest Zoom Follows the Native Limit

OldPoint reads `Core.getMinZoom()` and follows the game's currently enabled closest zoom level. In the local game bytecode, `MultiTextureFBO2` default levels include 0.25; game options filter the enabled levels, `getMinZoom()` returns the final enabled level, and `Core.getMinZoom()` applies `tileScale / 2`. The previously inspected local configuration used 0.5 with 2× textures; this is not a universal value.

`Layout` uses `cameraZoom = 0.32 * distance / 100`, giving a minimum distance of `nativeZoom * 100 / 0.32` relative to tile scale at the camera target plane. In that local configuration it is approximately 156.25, displayed rounded up to 157. This does not mean a perspective image matches the native orthographic image pixel for pixel.

Java refreshes the native lower bound during zoom capture and clamps current, target and remembered values. Wheel, vanilla Zoom In / Zoom Out key, controller and restore paths share the clamp, so a legacy `minimumDistance=10` cannot bypass it. One key press or controller wheel press is one vanilla zoom level: three smooth wheel notches, or one step in stepped mode. Lua displays the lower bound when applying settings in game, not from the main menu before native FBO levels exist. Users may choose a stricter minimum. The maximum retains the existing setting (600 in the inspected local configuration) rather than following the native farthest level. The default near plane remains 2.0 and is independent of zoom limits.

---

# 最近缩放跟随原版

读取当前游戏 `Core.getMinZoom()`，沿用原版当前启用的最近缩放档位。
本地游戏字节码中，`MultiTextureFBO2` 默认档位包含 0.25，实际最近档位由原版选项筛选；
`getMinZoom()` 返回已启用档位的末项，`Core.getMinZoom()` 还应用 tileScale / 2。
当前本机原版选项启用的最近档位是 0.5（2x 贴图）。

OldPoint 的 Layout 使用 `cameraZoom = 0.32 * distance / 100`，
以相机目标平面的图块比例为参照，换算下限为 `nativeZoom * 100 / 0.32`。
当前配置约为 156.25；界面以整数向上取整为 157。
这并不表示整幅透视画面能与原版正交投影逐点重合。

Java 在捕获缩放时更新原版下限，并限制 current、target 和 remembered。
滚轮、原版“放大/缩小”按键、手柄和恢复逻辑共享同一 clamp，因此旧配置中的 minimumDistance=10 不再绕过原版最近端。
按一次缩放键或手柄轮盘相当于原版一个缩放档位：平滑模式下为三格滚轮，分档模式下为一档。
Lua 在游戏内应用设置时同步显示下限；主菜单不提前查询尚未初始化的原版 FBO 档位。
用户仍可设置更严格的最近端。最远端沿用现有设置，本机为 600；不以原版最远档位替换它。

近裁面默认仍为 2.0；缩放限制与近裁面独立。
