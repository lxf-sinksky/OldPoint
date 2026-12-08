# Notes for Coding Agents

## Architecture

For capture or rendering changes, check [snapshot and drawing invariants](docs/architecture.md#capture-and-drawing-invariants) and, when changing room visibility or wall proxies, the [rendering constraints](docs/architecture.md#room-visibility-and-wall-proxies). For an external hook, verify the target method signature and call timing against the actual game or Viewpoint dependency.

## Code Standards

Follow [code standards](docs/code-standards.md) for Java formatting, Lua localization, and ZombieBuddy advice.

## Sources of Truth

| Question | Source |
| --- | --- |
| OldPoint runtime behavior | [Java sources](java/src/oldpoint/viewpoint/) and [client Lua](42/media/lua/client/) |
| External hook contracts | The actual game, Viewpoint, and ZombieBuddy dependencies used by the build |
| Mod version and declared compatibility | [`42/mod.info`](42/mod.info) |
| Build and test behavior | [`scripts/build.ps1`](scripts/build.ps1), [`scripts/test.ps1`](scripts/test.ps1), and [test sources](java/tests/) |

## Verification

Test commands and dependency configuration are in [development commands](scripts/README.md); existing coverage and its limitations are in the [test coverage map](java/tests/README.md). The build compiles Java with `javac --release 17`; no separate lint or type-check command is configured.

## Documentation Synchronization

- Before modifying a subsystem, use the [project map](docs/project-overview.md#find-a-change) to locate its documentation; read it and verify the implementation and callers.
- Update the owning documentation in the same PR when observable behavior, interfaces, runtime hooks, compatibility, or architectural invariants change. Update the development commands or coverage map when test entry points change.
- Internal refactoring that preserves these contracts does not require a documentation update.
- During review, compare documentation with the implementation and relevant tests. Distinguish offline test coverage from behavior verified in game.
- Document current behavior and its limitations, not the history of individual changes. Label historical test results and version-specific records as such.

## Release

Keep local test builds local. Synchronize GitHub `master` for a release only after the owner has uploaded that release to Steam Workshop; follow [CONTRIBUTING.md](CONTRIBUTING.md) for pull requests.
