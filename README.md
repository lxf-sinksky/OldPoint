# OldPoint

OldPoint 为《Project Zomboid》Build 42 的 Viewpoint 模组增加可游玩的俯视镜头，以及镜头、瞄准、交互和建筑遮挡的兼容处理。

This repository contains the source code for the OldPoint Project Zomboid mod. It adds a playable overhead camera to Viewpoint, with camera, aiming, interaction, and building occlusion adjustments.

## 版本 / Version

仓库版本以 [`42/mod.info`](42/mod.info) 的 `modversion` 为准。当前适配 Project Zomboid **42.23** 与 Project Viewpoint 正式版 **0.1.7.1**。仓库版本不等于已安装或已发布到创意工坊的版本。

See `modversion` in [`42/mod.info`](42/mod.info) for the repository version. OldPoint targets Project Zomboid **42.23** and the official Project Viewpoint **0.1.7.1** release. Installed and published Workshop versions may differ.

## 依赖 / Dependencies

- Project Zomboid Build 42.22
- Project Viewpoint 0.1.7 (the 0.1.6 release is incompatible with this build)
- PZVoxelStudioViewpoint (declared in `42/mod.info`)
- ZombieBuddy 2.3.0 or later, for Java patching
- JDK with `javac --release 17` support

These game and mod dependencies are **not included** in this repository. Their names and APIs remain the property of their respective owners.

游戏及模组依赖**不包含**在本仓库中；其名称和接口仍属于各自的所有者。

## 目录 / Layout

```text
42/                  Mod layout: Lua, translations, mod.info and generated JAR / 模组目录
java/src/            Java production code / Java 产品源码
java/tests/          Java tests and Python runners / 测试与模拟运行器
java/build/          Generated build and test files, Git-ignored / 生成文件，Git 忽略
scripts/             Build, test and local configuration / 构建、测试与本机配置
tools/               Developer tools / 开发工具
docs/                Architecture and design documentation / 架构与设计文档
.local/              Local dependencies and diagnostics, Git-ignored / 本机依赖和诊断，Git 忽略
```

`42` 是 Project Zomboid Build 42 的模组布局。Java 源码和测试按包路径组织；生成文件集中在 `java/build`。

`42` follows the Project Zomboid Build 42 mod layout. Java sources and tests follow package paths; generated files live in `java/build`.

## 构建 / Build

在 Windows PowerShell 中运行，并将参数换成你本机的实际路径：

Run in Windows PowerShell with paths appropriate to your machine:

```powershell
.\scripts\build.ps1 `
  -Jdk 'C:\path\to\jdk' `
  -ZombieBuddy 'C:\path\to\ZombieBuddy.jar' `
  -Viewpoint 'C:\path\to\Viewpoint.jar' `
  -Game 'C:\path\to\projectzomboid.jar'
```

构建也可读取 `.local/environment.psd1`，配置后直接运行 `.\scripts\build.ps1`。默认生成 `java/build/OldPoint.jar` 并复制到 `42/media/java/client/OldPoint.jar`；`-SkipPackage` 只生成构建产物。将 `42` 目录安装为 OldPoint 模组。`42/media/lua` 包含 Lua 源码和翻译。

The script also reads `.local/environment.psd1`, allowing `.\scripts\build.ps1` to run without arguments once configured. It builds `java/build/OldPoint.jar` and normally copies it to `42/media/java/client/OldPoint.jar`; `-SkipPackage` builds without copying. Install the `42` directory as the OldPoint mod. Lua sources and translations are under `42/media/lua`.

## 测试与开发 / Testing and development

初次接手或开始一项 AI 辅助开发任务，先看[项目地图](docs/project-overview.md)。测试入口和依赖配置见 [scripts/README.md](scripts/README.md)。测试范围见 [java/tests/README.md](java/tests/README.md)，架构见 [docs/architecture.md](docs/architecture.md)，项目规则见 [AGENTS.md](AGENTS.md)。

Start with the [project map](docs/project-overview.md). Development commands and local configuration: [scripts/README.md](scripts/README.md). Test coverage and limitations: [java/tests/README.md](java/tests/README.md).

## 参与开发 / Contributing

请从 `master` 创建修改分支，并通过 Pull Request 提交，由 `@lxf-sinksky` 审查。步骤见 [CONTRIBUTING.md](CONTRIBUTING.md)。

Base changes on `master` and submit a pull request for review by `@lxf-sinksky`. See [CONTRIBUTING.md](CONTRIBUTING.md).

## 许可证 / License

Copyright (C) 2026 sinksky. 本仓库中的 OldPoint 原创源码、脚本和翻译以 **GNU GPL v3.0 only** 授权，完整条款见 [LICENSE](LICENSE)（SPDX: `GPL-3.0-only`）。第三方游戏、模组及其素材不包含在本授权中；见 [THIRD_PARTY.md](THIRD_PARTY.md)。

Copyright (C) 2026 sinksky. Original OldPoint code, scripts, and translations in this repository are licensed under **GNU GPL v3.0 only** (SPDX: `GPL-3.0-only`). See [LICENSE](LICENSE). Third-party games, mods, and assets are outside this license.
