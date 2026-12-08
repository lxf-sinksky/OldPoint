# Code Standards for Agents

## Java

- Follow [`.editorconfig`](../.editorconfig): four-space indentation and a 120-column limit. Use expanded braces for every control-flow body. Extract complex expressions into meaningfully named local variables.
- Match surrounding style. Keep unrelated formatting, string contents, import order, and behavior unchanged.

## Lua Localization

- Use `getText("UI_OldPoint_...")` for every player-facing menu, dialog, option, or tooltip string. Keep visible text, including Chinese text, out of Lua literals.
- Add each new key to all four files: [`CN/UI_CN.txt`](../42/media/lua/shared/Translate/CN/UI_CN.txt), [`CN/UI.json`](../42/media/lua/shared/Translate/CN/UI.json), [`EN/UI_EN.txt`](../42/media/lua/shared/Translate/EN/UI_EN.txt), and [`EN/UI.json`](../42/media/lua/shared/Translate/EN/UI.json). Keep key sets identical and save the files as UTF-8.
- Before preparing a local install or Workshop package, inspect changed UI code for hardcoded visible text and verify its referenced keys in all four files.

## ZombieBuddy Advice

- Call only public OldPoint bridge methods on public classes from inlined advice. Keep private and package-private state, nested types, methods, and compiler-generated lambda helpers behind the bridge.
- Verify cross-package bytecode access with real inlining before installing new or changed advice.
