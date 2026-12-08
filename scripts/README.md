# Development Commands

Run commands from the repository root in Windows PowerShell. Scripts locate the repository from their own paths and write generated build and test files to the Git-ignored `java/build/` directory.

## Dependencies

Provide a JDK capable of reading the game dependencies (the local setup uses JDK 25 and targets Java 17), plus the game, Viewpoint, and ZombieBuddy JARs. Simulated and reference tests also need Python 3. Copy `scripts/environment.example.psd1` to `.local/environment.psd1` and fill in local paths. Explicit parameters override the shared configuration:

```powershell
.\scripts\build.ps1 -Jdk 'C:\path\to\jdk' -ZombieBuddy 'C:\path\to\ZombieBuddy.jar' -Viewpoint 'C:\path\to\Viewpoint.jar' -Game 'C:\path\to\projectzomboid.jar'
```

## Build

```powershell
.\scripts\build.ps1
.\scripts\build.ps1 -SkipPackage
```

Both compile `java/src/` into `java/build/OldPoint.jar`. By default the JAR is also copied to `42/media/java/client/OldPoint.jar`; `-SkipPackage` only produces the build artifact. Neither command runs tests.

## Tests

```powershell
.\scripts\test.ps1
.\scripts\test.ps1 -Suite Camera
.\scripts\test.ps1 -Suite Occlusion,Hooks
.\scripts\test.ps1 -Suite Reference
.\scripts\test.ps1 -Suite All
```

| Suite | Scope |
| --- | --- |
| Camera | Lifecycle, drag input, frame capture, drawing, and exceptional cleanup. |
| Occlusion | Indoor/outdoor selection, topology and contours, object opacity, rule packing, geometry, and projection boundaries. |
| Hooks | Real ByteBuddy inlining across packages, projection, vision, controller logic, and Lua menus. |
| Reference | Native column selection, bytecode templates, independent screen-projection queries, and contour models. |
| All | All suites above. |

The default is Camera, Occlusion, and Hooks. Each run rebuilds the test JAR in `java/build/`, does not overwrite the distribution JAR, and stops on failure. The four build dependency parameters are also accepted by tests. Point `-Game` to the JAR in a complete game installation: Hooks also reads `stdlib.lua` and `media/lua/client/ISUI/ISJoystickButtonRadialMenu.lua`; Occlusion reads `media/newtiledefinitions.tiles`.

Run Reference for occlusion algorithm changes or dependency upgrades. Generated queries and results stay in `java/build/`, not `docs/`. See [test coverage and limitations](../java/tests/README.md). The [Surface Fix test](../docs/surface-fix-compatibility.md#回归检查) is separate from `All`; it overwrites the **repository's** distribution JAR but does not deploy it to the installed game.

## Native Reference Tools

`tools/verify_native_wall_contours.py` also requires local decompiled game source and textures; use `--help`. It is not a default test. Keep research, screenshots, and one-off results in `.local/`, and reproducible temporary queries and test outputs in `java/build/`. None of these commands deploys to an installed Workshop mod.

---

# 开发命令

在仓库根目录用 PowerShell 运行。脚本按自身位置定位仓库；构建和验证生成文件集中写入 Git 忽略的 `java/build/`。

## 依赖配置

准备能读取游戏依赖字节码的 JDK（本机使用 JDK 25，输出为 Java 17），以及游戏、Viewpoint 和 ZombieBuddy JAR。涉及模拟环境或参考对照的测试另需 Python 3。

将 `scripts/environment.example.psd1` 复制为 `.local/environment.psd1` 并填写路径。构建、测试共用配置读取与依赖检查，显式参数优先。

```powershell
.\scripts\build.ps1 -Jdk 'C:\path\to\jdk' -ZombieBuddy 'C:\path\to\ZombieBuddy.jar' -Viewpoint 'C:\path\to\Viewpoint.jar' -Game 'C:\path\to\projectzomboid.jar'
```

## 构建

配置本机依赖后：

```powershell
.\scripts\build.ps1
.\scripts\build.ps1 -SkipPackage
```

两种方式均编译 `java/src/`，生成 `java/build/OldPoint.jar`。默认还将 JAR 复制到模组分发目录 `42/media/java/client/OldPoint.jar`；`-SkipPackage` 只生成构建产物。均不自动运行测试。

## 测试

```powershell
.\scripts\test.ps1
.\scripts\test.ps1 -Suite Camera
.\scripts\test.ps1 -Suite Occlusion,Hooks
.\scripts\test.ps1 -Suite Reference
.\scripts\test.ps1 -Suite All
```

| 分组 | 内容 |
| --- | --- |
| Camera | 生命周期、拖动输入、帧捕获、绘制与异常清理 |
| Occlusion | 室内外选择、拓扑与轮廓、对象透明度、规则打包、几何和投影边界 |
| Hooks | 真实 ByteBuddy 内联后的跨包执行、渲染投影、视野、手柄逻辑及 Lua 菜单 |
| Reference | 原版列选择、游戏字节码模板、独立屏幕投影查询与轮廓模型对照 |
| All | 以上全部 |

默认运行 Camera、Occlusion、Hooks。每次先重新构建，使用 `java/build/OldPoint.jar`，不覆盖分发目录的 JAR。失败即停止。测试接受与构建相同的四个依赖路径参数。

`-Game` 建议指向完整游戏安装目录中的 JAR，而不是单独复制出来的 JAR：Hooks 从同目录读取 `stdlib.lua` 和 `media/lua/client/ISUI/ISJoystickButtonRadialMenu.lua`，Occlusion 读取 `media/newtiledefinitions.tiles`。

Reference 适合遮挡算法变更或依赖升级时运行。投影查询、参考结果和轮廓模型结果写入 `java/build/`；不把运行报告写回 `docs/`。覆盖和局限见[测试说明](../java/tests/README.md)。

Surface Fix 兼容测试另有[独立入口](../docs/surface-fix-compatibility.md#回归检查)，不属于 `All`。该入口会更新**仓库内**模组目录的分发 JAR，但不部署到游戏安装目录。

## 原版参考工具

额外的原版图集对照工具 `tools/verify_native_wall_contours.py` 需要本机反编译源码与贴图，使用 `--help` 查看参数；它不属于默认测试。研究报告、截图和一次性结果保存在 `.local/`，可复现的临时查询和测试输出保存在 `java/build/`。

以上入口都不会部署到已安装的创意工坊模组。
