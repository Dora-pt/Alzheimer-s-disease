# shell-tauri

Tauri v2 桌面壳，渲染进程为 Vue 3 + TypeScript + Vite。

- 开发：`pnpm dev`（前端）或 `pnpm tauri dev`（桌面窗口）
- 构建：`pnpm build`（前端产物）或 `pnpm tauri build`（安装包）
- 安全基线：CSP 在 `src-tauri/tauri.conf.json` 中开启；capabilities 只保留 `core:default`；不集成 opener/shell 等插件。
- 量表定义从 `public/scales/` 读取，渲染前经 `@r4/renderer` 严格校验。
