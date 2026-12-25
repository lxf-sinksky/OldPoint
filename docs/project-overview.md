# OldPoint Project Map and Development Baseline

**Source snapshot:** 2026-12-08, `upstream/master` commit `0b3d4c0`, OldPoint `0.6.164`. This map was updated against that commit. See [`42/mod.info`](../42/mod.info) for the version and declared dependencies of the checked-out source.

## Project and Runtime

OldPoint is a client-side Project Zomboid Build 42 mod that adds a playable overhead view to Viewpoint and adapts camera movement, mouse and controller aiming, interaction, vision, and building occlusion. The game supplies the world, player, native input, and Lua runtime; Viewpoint owns view state and rendering; ZombieBuddy supplies Java hooks and Lua exposure. The target combination is game `42.23`, official Viewpoint `0.1.7.2`, its `PZVoxelStudioViewpoint` model mod, and ZombieBuddy `2.3.0` or later.

- [`42/`](../42/) is the mod distribution tree: metadata, Lua, translations, and the packaged `OldPoint.jar`.
- [`java/src/oldpoint/viewpoint/`](../java/src/oldpoint/viewpoint/) contains the Java product code in one package; [`java/tests/`](../java/tests/) contains offline tests and fixtures.
- [`scripts/`](../scripts/) contains PowerShell build and test entry points; [`tools/`](../tools/) contains native-reference and independent geometry tools. This is not a Gradle or Maven project.
- `.local/` contains ignored machine-specific configuration and diagnostics; `java/build/` contains ignored build outputs, fixtures, and reports. Neither is a shared source of project knowledge.

## Find a Change

These are starting points, not exhaustive call graphs. For external hooks, verify the target signature and execution timing first. See [architecture](architecture.md) for snapshot and rendering invariants.

| Task | Starting points | Validation |
| --- | --- | --- |
| Camera modes, orbit, zoom, vehicle camera | `Bridge`, `CameraController`, `ViewpointCameraAdapter`, `OrbitInput`, `Zoom`; vehicle pan: `AimCamera`, `DrivingCameraFrame` | Camera; add Hooks for hooks or projection; exercise normal, overhead, and vehicle transitions in game. |
| Projection, drawing, tilt-shift, flicker | `CameraCapture`, `CameraDrawing`, `ProjectionDepth`, `TiltShift` | Camera and Hooks; check picking, distant scenes, and active rendering paths in game. |
| Controller aiming, panel, item menu | `GamepadAim`, `GamepadCursorMotion`, `ControllerCameraControl`, `ControllerItemMenu`, `ControllerLootGroup`, and `OldPoint_Controller*.lua` | Hooks; check hold/release, focus, disconnect, and other camera modes in game. |
| Picking, context menu, containers | `Pointer`, `MouseInteraction`, `WorldContext`, `OldPoint_WorldContext.lua`, `PickTargets`, `LootHighlight` | Hooks covers some interfaces; test ground, floors, occluders, and same-square containers, boarded doors and windows, and multi-container outlines in game. |
| Walls, roofs, openings, furniture occlusion | `Interior` → selection and geometry → `OcclusionSnapshot` → `OcclusionRules`, `OcclusionRendering`, `CutawayData` | Occlusion; add Reference for geometry or dependency changes; inspect rendering passes in game. |
| Vision shading and character visibility | `VisionSystem`, `SightBits`, `VisionShade`, `VisionFade`, `ZombieVisibility` | Hooks includes `VisionHeadingTest`; inspect native vision, vehicle direction, terrain, openings, and models in game. |
| Settings, text, compatibility patches | `OldPoint_Options.lua`, `Bridge`, `SettingsMirror`; patches also live throughout the Java package | Check all four CN/EN TXT and JSON key sets; run Hooks for patches and test optional mods both present and absent. |
| Stair view, search mode, furniture interaction | `StairView`, `SearchShade`, `OverheadCompat`, `OldPoint_Forage.lua`, `OldPoint_Furniture.lua` | Stair lighting and visibility, search effects, and furniture actions need in-game checks. |
| Controller inventory, reload and backpack | `ControllerLootNavigation`, `BackpackPanel`, `OldPoint_ControllerBackpack.lua`, `OldPoint_ButtonPrompts.lua` | Hooks includes controller Lua fixtures; verify the relevant controller flows in game. |

## Documentation Map

| Question | Sources |
| --- | --- |
| Installation, version, dependencies | [README](../README.md), [mod metadata](../42/mod.info), [third-party dependencies](../THIRD_PARTY.md) |
| Project rules and contributions | [AGENTS.md](../AGENTS.md), [CONTRIBUTING.md](../CONTRIBUTING.md). Confirm remote names before syncing; on this checkout the official remote is `upstream`. Do not push directly to `master` or treat local test builds as releases. |
| Module responsibilities and state | [Architecture](architecture.md), [wall cutaway](continuous-cutaway-projection.md), [object fade](object-fade.md), [depth range](overhead-depth-range.md), [zoom](zoom-limits.md), and [Surface Fix](surface-fix-compatibility.md). |
| Running tests and interpreting coverage | [Development commands](../scripts/README.md), [test coverage](../java/tests/README.md), and [`scripts/test.ps1`](../scripts/test.ps1) for actual suite selection and order. |

The `0.6.164` upstream metadata declares `Viewpoint` and `PZVoxelStudioViewpoint` as required mods. [PR #18](https://github.com/lxf-sinksky/OldPoint/pull/18) has been merged; the current upstream also includes controller changes outside that PR. Installed and Workshop versions are not verified by this source snapshot.

## Local Test Baseline

The following results are historical: they were run on 2026-12-06 at `37758f5`, not on the newer `0b3d4c0` source. They used local dependencies configured in `.local/environment.psd1`, JDK `25.0.5.0.3`, and Python `3.12.3`. `test.ps1` builds a Java 17-targeted test JAR without overwriting the distribution JAR or deploying the mod. These are local results, not CI results.

| Check | Result at the snapshot |
| --- | --- |
| Product build | Passed; output is `java/build/OldPoint.jar`. |
| `test.ps1 -Suite All` | Stopped in the first Camera runner; other suites were run separately. |
| Camera | The `disable` scenario in `run_camera_tests.py` failed `Disable preserves third-person base`. Whether product behavior, the simulation, or the expected behavior is at fault remains unconfirmed. |
| Occlusion | `run_cutaway_tests.py` could not compile `RoomWallOcclusion` because its explicit source list omitted `SquareObjects`. The product JAR compiled; subsequent occlusion tests did not run. |
| Hooks | Passed separately, including ByteBuddy inlining, projection, Java/Lua controller tests, and seven vehicle vision scenarios. |
| Reference | Passed separately, including native bytecode, independent screen projection, and contour-model comparisons. |
| Surface Fix and in-game acceptance | Not run. Surface Fix is outside `All`; GPU uploads, the complete hook chain, visual output, input devices, and frame time require separate verification. |

Upstream `0b3d4c0` changes the Camera assertions and adds `SquareObjects` to the Occlusion fixture. These changes address the specific observations above, but the newer suites have not been run here; their current results are unknown.

### Shooting diagnostics

Features > DEBUG includes a scene object inspector, off by default. In overhead view, hover over a static object to see VP's world coordinates, object type, sprite name and ID, and index within its square. Cyan boxes mark a nearby mesh surface match. Yellow boxes indicate a model bounding box estimate. A sprite ID can be shared by multiple instances. The inspector skips moving objects and solid floors and may show coordinates alone. It does not identify individual parts of a single model.

Improved aim requests and resolves a scene sample at the mouse or controller reticle during UI drawing independently of the inspector toggle. The toggle controls the overlay. Character selection retains priority. For transparent glass, `WindowSurface` checks closed, intact native windows up to five scene units in front of the depth sample. Ordinary and full-height panes use approximate rectangles, so custom frames can differ. The current ray must still intersect the pane. The contact display keeps its identity for coincident surfaces in the same square. The game retains collision and breakage decisions. Other static scenery uses tile meshes and texture masks, with depth or floor fallback. The inspector shows the reticle centre before spread.

The shot log queues local firearm collision results, including zombie body parts and object identifiers reported by the combat pipeline. Shots without a reported target show "No confirmed hit". The HUD keeps the last five lines and fades them out. Unlimited ammunition uses the single-player reload callbacks and preserves the weapon's existing ammunition count; safe mode still blocks firing.
