# Engineering Standards: Magpie, Grok Bot Field Notes, and OldPoint

Research snapshot: 2026-12-06. This is a comparison and proposal, not a new set of OldPoint requirements. No external checks were run; the findings concern the documents, test source, workflows, and recorded evidence inspected.

## What the sources establish

- **Magpie** uses `AGENTS.md` to route design and review work to [subsystem references](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/docs/subsystems/README.md) and [code standards](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/docs/code-standards.md). Its references cover runtime paths, ownership, state changes, compatibility/failure behavior, source links and verification. PR descriptions state the trigger and before/after behavior; reviewers trace callers and verify the claim against source and evidence. See the [agent index](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/AGENTS.md) and an [example hook contract](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/docs/subsystems/gateway-request-hooks.md).
- **A Magpie rule says what a reviewer looks at.** The standards cover the whole input-to-result path and sibling cases, require a bug test that fails for the expected reason on old code, and ask for the reviewed commit and what was run or not run. Existing red tests on `main` should be fixed or tracked, not treated as a passing baseline. The [test workflow](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/.github/workflows/test.yml) implements formatting, vet and a multi-OS test matrix. Not everything is CI: the standards call out local GUI checks. For example, [Settings switch order](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/internal/gui/tests/settings-off-on-order.test.cjs) traverses tabs in two browser engines and five languages, with fake APIs and an option to run against older assets. The [inspected head](https://github.com/yetone/magpie/commit/617c8ca84957a6060a3bcffbde6f5403b94c99fc) records focused passes, a failure against older assets, visual inspection, and what was not tried at that point.
- **Grok Bot is an ambiguous name.** The closest public match for the workflow comparison is [Grok Bot Field Notes](https://github.com/unicodef1wn/grokbot-field-notes/blob/02780c04ef5f412b28573bce6f82afd15d195d1f/README.md), explicitly an observer's distillation of the [Grok Bot Galaxy livestream](https://luma.com/3ifrgttw), **not xAI's internal engineering policy**. Its [verification guide](https://github.com/unicodef1wn/grokbot-field-notes/blob/02780c04ef5f412b28573bce6f82afd15d195d1f/agents/VERIFICATION.md) proposes a repeatable driver that starts from known state, runs named flows, produces evidence, and returns nonzero on failure. Its [PR template](https://github.com/unicodef1wn/grokbot-field-notes/blob/02780c04ef5f412b28573bce6f82afd15d195d1f/.github/PULL_REQUEST_TEMPLATE.md) asks for the original reproduction, evidence appropriate to the change, scope, and human approval where applicable. These are published workflow proposals, not proof of checks enforced on the Grok Bot product.
- **First-party corroboration for the method, not the product:** the public [PStack bug-fix playbook](https://github.com/cursor/plugins/blob/e73df471cd4bd918367e99f3dd/pstack/skills/poteto-mode/playbooks/bug-fix.md) prescribes reproducing on the affected surface, ruling out causes with runtime evidence, then using the same reproduction to verify the fix. Unit tests alone do not establish that a runtime bug is gone. This is a separate workflow source, not an xAI policy document.

## Translate the practices, not the stack

| Practice | OldPoint today | Proposed next step |
| --- | --- | --- |
| Rules carry observable review criteria | [Code standards](code-standards.md) gives style, localization and bridge rules. [Project map](project-overview.md#find-a-change) names suites, but the review record is not standardized. | Add a small rule → evidence table and a PR template: trigger, before/after, unchanged adjacent case, exact commit and dependency versions, checks/results, and not run. |
| Regression evidence covers the runtime path | `Hooks` already exercises actual ByteBuddy inlining and production Java/Lua; simulations and [render invariants](architecture.md#capture-and-drawing-invariants) cover part of the path, not game output. | For a hook fix, show the failure and pass at the same seam. For a visual change, give the exact scene, dependency versions, camera/renderer settings and before/after; distinguish game evidence from simulation. |
| A rule becomes a guard when it is cheap to check | Localization currently requires a human to compare four files. No GitHub Actions workflow is tracked. | First guard: parse both TXT and JSON translations, detect duplicates and mismatched keys, and check literal `UI_OldPoint_` references in client Lua. Start with a check that needs no game JAR. Keep game-dependent checks on an appropriately configured machine. |
| Test baseline and environment are explicit | The [local baseline](project-overview.md#local-test-baseline) recorded Camera's `disable` assertion failure and Occlusion's missing `SquareObjects` in fixture compilation. Those were recorded results, not retested for this note. | Investigate Camera's intended fallback, repair the Occlusion fixture, and rerun suites independently and together. Record dependency versions and distinguish a missing dependency, a test failure and a skipped check. |
| References document contracts that reviews use | OldPoint has architectural state and ownership invariants but many entries in the project map are lists of classes. | Pilot one reference for capture → draw, with entry hook, state owner and lifetime, normal-view fallback, cleanup on throw, and the test and game path protecting each invariant. Do not write a separate reference for every Java class. |

**Suggested first slice:** restore the Camera/Occlusion baseline as separate fixes, then test the approach on localization by pairing one executable guard with one PR evidence row. Keep `AGENTS.md` an index. Do not copy Magpie's Go/platform matrix, the Grok notes' auto-merge policy, or introduce a standalone lessons file. OldPoint can keep the Workshop owner as the release gate and put durable constraints in their owning references.

---

# 工程标准对照：Magpie、Grok Bot Field Notes 与 OldPoint

调研日期：2026-12-06。本文是对照与建议，不是已经启用的新规。本次核对了公开文档、测试源码、工作流和提交中的验证记录，没有运行外部项目的检查。

## 查到的标准

- **Magpie 把 Agent 指引、子系统契约和评审标准分开。** [子系统索引](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/docs/subsystems/README.md) 要求记录真实调用路径、状态归属、失败和兼容行为、源码及验证入口。PR 写触发条件和修改前后的可观察差异，评审沿调用方核对，而不是只看 diff。参见 [AGENTS.md](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/AGENTS.md) 与 [Hook 契约示例](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/docs/subsystems/gateway-request-hooks.md)。
- **Magpie 写明评审看什么证据。** [代码标准](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/docs/code-standards.md) 要求验证完整路径和同类分支；修复测试应当在旧代码上因预期行为失败，并记录评审的提交和未执行的检查。主分支已有红测也不能算通过。[CI](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/.github/workflows/test.yml) 实现了格式检查、vet 和多系统测试，但 GUI 测试仍有本机环节。[设置开关顺序测试](https://github.com/yetone/magpie/blob/617c8ca84957a6060a3bcffbde6f5403b94c99fc/internal/gui/tests/settings-off-on-order.test.cjs) 在两种引擎、五种语言下检查实际渲染出的控件，并能换成旧资源验证会失败。[本次抽查的提交](https://github.com/yetone/magpie/commit/617c8ca84957a6060a3bcffbde6f5403b94c99fc) 明确记录了旧版本失败、局部通过、截图检查以及当时未验证的范围。
- **Grok Bot 这里采用最贴近主题的公开资料。** [Grok Bot Field Notes](https://github.com/unicodef1wn/grokbot-field-notes/blob/02780c04ef5f412b28573bce6f82afd15d195d1f/README.md) 是旁观者对团队直播的整理，**不是 xAI 的内部工程标准**。[验证指南](https://github.com/unicodef1wn/grokbot-field-notes/blob/02780c04ef5f412b28573bce6f82afd15d195d1f/agents/VERIFICATION.md) 建议用可重复入口，从已知状态运行命名场景，产出证据，并在失败时返回非零退出码。[PR 模板](https://github.com/unicodef1wn/grokbot-field-notes/blob/02780c04ef5f412b28573bce6f82afd15d195d1f/.github/PULL_REQUEST_TEMPLATE.md) 要求写明复现步骤、适配改动类型的证据、范围和人工审批边界。另一个独立的一手参考是 [PStack 的 bug-fix 流程](https://github.com/cursor/plugins/blob/e73df471cd4bd918367e99f3dd/pstack/skills/poteto-mode/playbooks/bug-fix.md)：在实际出问题的环境复现，用运行证据排除其它原因，再用同一复现验证修复；不是 xAI 政策。

## OldPoint 优先补什么

| 缺口 | 建议 |
| --- | --- |
| 标准写了规则，未约定评审看什么 | 给[代码标准](code-standards.md)加简短的「规则 → 验证证据」表；PR 写触发条件、前后行为、不应改变的相邻场景、验证提交/依赖版本、命令结果及未跑项。 |
| 已有真实 Hook 测试，但离线结果不等于游戏表现 | 改 Hook 要在同一测试入口给出失败→通过；渲染变更用同一存档场景、相机及渲染配置对比，分别标明模拟和游戏内证据。 |
| 翻译一致性可以机械判断，仍靠人查四个文件 | 先做无需游戏 JAR 的检查：解析中英 TXT/JSON、查重复和键差、查 Lua 中字面 `UI_OldPoint_` 引用。依赖游戏的检查留给配置齐全的机器。 |
| 已知基线问题没有因此变成可用门槛 | 分开处理 [Camera 的关闭回退断言与 Occlusion 夹具编译](project-overview.md#local-test-baseline)，再跑独立分组与全量。区分依赖缺失、测试失败和未运行。本文没有重新跑基线。 |
| 有模块地图，但部分条目只是类名列表 | 先做一个捕获→绘制的契约样板：入口 Hook、状态归属和寿命、普通视角回退、异常清理，以及各自对应的测试和游戏内场景。无需给每个类单开文档。 |

**建议第一步：**先分别修复 Camera/Occlusion 基线，再用「一个翻译检查 + 一个 PR 证据字段」试行。保留短 `AGENTS.md`，不复制 Go 检查、自动合并或独立经验文件；创意工坊发布仍由负责人把关，长期约束留在对应的专项文档里。
