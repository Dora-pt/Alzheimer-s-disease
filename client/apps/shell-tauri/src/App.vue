<template>
  <router-view />
</template>

<style>
:root {
  color-scheme: light;

  /* 品牌：临床青绿 */
  --brand-900: #073c38;
  --brand-800: #0b4f4a;
  --brand-700: #0f5f58;
  --brand-600: #0f766e;
  --brand-500: #14958a;
  --brand-300: #7cc9bf;
  --brand-100: #dcf0ed;
  --brand-50: #eef7f5;

  /* 中性色 */
  --ink-900: #14212b;
  --ink-700: #33414d;
  --ink-500: #64748b;
  --ink-400: #8a97a3;
  --line: #d9e0e3;
  --line-strong: #b9c5c9;
  --canvas: #f3f5f4;
  --paper: #ffffff;

  /* 语义色 */
  --danger: #b42318;
  --danger-bg: #fef3f2;
  --success: #0e7c66;
  --amber: #b45309;

  /* 字体 */
  --font-ui: "Segoe UI", "Microsoft YaHei", "PingFang SC", "Noto Sans SC", system-ui, sans-serif;
  --font-serif: "Source Han Serif SC", "Songti SC", "SimSun", serif;

  /* 圆角与阴影 */
  --radius-sm: 6px;
  --radius: 10px;
  --radius-lg: 16px;
  --shadow-sm: 0 1px 2px rgba(16, 32, 40, 0.06), 0 1px 3px rgba(16, 32, 40, 0.08);
  --shadow-md: 0 12px 28px -16px rgba(9, 45, 43, 0.3), 0 2px 6px rgba(9, 45, 43, 0.06);
  --shadow-lg: 0 28px 64px -28px rgba(9, 45, 43, 0.4);

  font-family: var(--font-ui);
  font-size: 15px;
  line-height: 1.6;
  color: var(--ink-900);
  background: var(--canvas);
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
  text-rendering: optimizeLegibility;
}

* {
  box-sizing: border-box;
}

html,
body,
#app {
  height: 100%;
  margin: 0;
}

body {
  background: var(--canvas);
}

h1,
h2,
h3,
h4,
p {
  margin: 0;
}

h1,
h2,
h3,
h4 {
  font-weight: 650;
  letter-spacing: -0.01em;
}

button,
input,
select,
textarea {
  font: inherit;
  color: inherit;
}

button {
  cursor: pointer;
}

a {
  color: inherit;
  text-decoration: none;
}

::selection {
  background: var(--brand-100);
  color: var(--brand-900);
}

:focus-visible {
  outline: 2px solid var(--brand-500);
  outline-offset: 2px;
}

/* 滚动条 */
::-webkit-scrollbar {
  width: 10px;
  height: 10px;
}
::-webkit-scrollbar-thumb {
  background: #c8d2d0;
  border: 3px solid var(--canvas);
  border-radius: 99px;
}
::-webkit-scrollbar-thumb:hover {
  background: #a9b7b4;
}
::-webkit-scrollbar-track {
  background: transparent;
}

/* ============ 通用组件类 ============ */

.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.45rem;
  height: 40px;
  padding: 0 18px;
  border: 1px solid transparent;
  border-radius: 8px;
  font-size: 14px;
  font-weight: 600;
  white-space: nowrap;
  transition: background-color 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease,
    color 0.15s ease;
}

.btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.btn-primary {
  background: var(--brand-700);
  color: #fff;
  box-shadow: 0 1px 2px rgba(7, 60, 56, 0.25);
}

.btn-primary:hover:not(:disabled) {
  background: var(--brand-800);
}

.btn-secondary {
  background: var(--paper);
  border-color: var(--line-strong);
  color: var(--ink-700);
}

.btn-secondary:hover:not(:disabled) {
  border-color: var(--brand-300);
  color: var(--brand-800);
  background: var(--brand-50);
}

.btn-ghost {
  background: transparent;
  color: var(--ink-500);
}

.btn-ghost:hover:not(:disabled) {
  background: rgba(15, 118, 110, 0.08);
  color: var(--brand-800);
}

.btn-lg {
  height: 46px;
  padding: 0 24px;
  font-size: 15px;
}

/* 页头小标签 */
.eyebrow {
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: var(--brand-700);
}

/* 信息胶囊 */
.chip {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  height: 26px;
  padding: 0 10px;
  border-radius: 99px;
  border: 1px solid var(--brand-100);
  background: var(--brand-50);
  color: var(--brand-800);
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.chip-muted {
  background: #f4f6f5;
  border-color: var(--line);
  color: var(--ink-500);
}

/* 页面通用头 */
.page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  flex-wrap: wrap;
  margin-bottom: 22px;
}

.page-head h2 {
  margin-top: 6px;
  font-size: 26px;
  line-height: 1.25;
  color: var(--ink-900);
}

.page-head .head-sub {
  margin-top: 4px;
  color: var(--ink-500);
  font-size: 13px;
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

@media (max-width: 720px) {
  .page-head h2 {
    font-size: 22px;
  }
}

/* ============ 页面通用元素 ============ */

.panel {
  background: var(--paper);
  border: 1px solid #e3e9e6;
  border-radius: 14px;
  box-shadow: var(--shadow-sm);
  padding: 20px 22px;
}

.panel-title {
  margin-bottom: 14px;
  font-size: 15px;
  color: var(--ink-900);
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.field > label,
.field-label {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink-700);
}

.field .req {
  color: var(--danger);
  margin-left: 2px;
}

.input,
.select,
.textarea {
  width: 100%;
  height: 38px;
  padding: 0 11px;
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  background: #fff;
  font-size: 14px;
  color: var(--ink-900);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.textarea {
  height: auto;
  min-height: 74px;
  padding: 8px 11px;
  resize: vertical;
  line-height: 1.6;
}

.select {
  padding-right: 26px;
}

.input::placeholder,
.textarea::placeholder {
  color: var(--ink-400);
}

.input:focus,
.select:focus,
.textarea:focus {
  outline: none;
  border-color: var(--brand-500);
  box-shadow: 0 0 0 3px rgba(20, 149, 138, 0.13);
}

.input:disabled,
.select:disabled,
.textarea:disabled {
  background: #f4f6f5;
  color: var(--ink-400);
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px 16px;
}

.form-grid .span-2 {
  grid-column: 1 / -1;
}

.alert {
  padding: 11px 14px;
  border: 1px solid transparent;
  border-radius: 10px;
  font-size: 13px;
  line-height: 1.6;
}

.alert-danger {
  border-color: #f3c2bd;
  border-left: 4px solid var(--danger);
  background: var(--danger-bg);
  color: #8f1d14;
}

.alert-amber {
  border-color: #f0d9a8;
  border-left: 4px solid #d99b33;
  background: #fbf7ee;
  color: #7a4e0c;
}

.alert-success {
  border-color: #bfe3d8;
  border-left: 4px solid var(--success);
  background: #eef9f5;
  color: #0b5f4f;
}

.alert-info {
  border-color: var(--brand-100);
  border-left: 4px solid var(--brand-500);
  background: var(--brand-50);
  color: var(--brand-800);
}

.badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 24px;
  padding: 0 9px;
  border: 1px solid transparent;
  border-radius: 99px;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.badge-idle {
  background: #f4f6f5;
  border-color: var(--line);
  color: var(--ink-500);
}

.badge-draft {
  background: #fbf7ee;
  border-color: #ecd9b3;
  color: #8a5a12;
}

.badge-done {
  background: #eef9f5;
  border-color: #bfe3d8;
  color: var(--success);
}

.badge-locked {
  background: #eef2f5;
  border-color: #cfd9e2;
  color: #3d556b;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13.5px;
}

.data-table th {
  padding: 10px 12px;
  border-bottom: 1px solid var(--line);
  color: var(--ink-500);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.03em;
  text-align: left;
  white-space: nowrap;
}

.data-table td {
  padding: 12px;
  border-bottom: 1px solid #edf1ef;
  vertical-align: middle;
}

.data-table tbody tr:last-child td {
  border-bottom: none;
}

.data-table tbody tr:hover td {
  background: #fafcfb;
}

.data-table td .link {
  white-space: nowrap;
}

.empty-state {
  padding: 32px 16px;
  text-align: center;
  color: var(--ink-400);
  font-size: 13.5px;
}

.link {
  color: var(--brand-700);
  font-weight: 600;
}

.link:hover {
  text-decoration: underline;
}

.modal-backdrop {
  position: fixed;
  inset: 0;
  z-index: 60;
  display: grid;
  place-items: center;
  padding: 24px;
  background: rgba(10, 28, 27, 0.42);
  backdrop-filter: blur(2px);
}

.modal {
  width: min(660px, 100%);
  max-height: 88vh;
  overflow: auto;
  padding: 24px 26px;
  background: var(--paper);
  border-radius: 16px;
  box-shadow: var(--shadow-lg);
}

.modal.narrow {
  width: min(480px, 100%);
}

.modal-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.modal-title {
  margin-top: 4px;
  font-size: 19px;
  color: var(--ink-900);
}

.modal-close {
  flex: none;
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--ink-500);
  font-size: 18px;
}

.modal-close:hover {
  background: #f1f4f3;
  color: var(--ink-900);
}

.modal-foot {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--line);
}

@media (max-width: 640px) {
  .form-grid {
    grid-template-columns: 1fr;
  }
  .table-wrap .data-table {
    min-width: 560px;
  }
}
</style>
