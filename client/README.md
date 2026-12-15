# 老年痴呆症量表输入系统前端骨架（Tauri v0.2）

Windows 桌面客户端骨架：Tauri v2 + Vue 3 + TypeScript + Vite，pnpm workspace。

## 目录

```
apps/shell-tauri       桌面壳（Tauri v2 + Vue 应用）
packages/renderer      元数据严格校验器（对齐《量表元数据规范 v1.8》）
packages/components    图卡、计时、字号切换组件
```

## 常用命令

```bash
pnpm install
pnpm dev            # 在 apps/shell-tauri 下启动前端开发服务器
pnpm type-check
pnpm lint
pnpm test
pnpm build
```

Tauri 本地运行与打包在 `apps/shell-tauri` 下执行 `pnpm tauri dev` / `pnpm tauri build`，需要 Rust 工具链与 WebView2 运行时（Windows 10/11 自带）。

## 边界

- 一期只保存原始答案，**不计分、不展示分数**；计分在二期同一提交端点启用。
- 正式刺激图卡（BNT 等）不得进入本仓库或任何云端，页面只使用占位图；正式图卡从受控本地 assets 目录加载。
- 渲染器对未知字段、未知题型、未知插件、重复编码、错误引用一律硬失败，不做降级。
- 访问令牌只驻留内存，不写入 localStorage；刷新令牌后续经 Tauri 受控命令加密持久化。
- 断网草稿经 `services/encrypted-draft.ts` 调用 Tauri 命令，并由 Windows DPAPI 按当前系统用户加密；不支持 DPAPI 的环境直接返回不可用，禁止降级为明文 localStorage。
- 不启用 opener、shell 等原生插件；IPC 能力按白名单逐步开放。
