import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
import { resolve } from "path";
import process from "node:process";

const host = process.env.TAURI_DEV_HOST;

export default defineConfig(() => ({
  plugins: [vue()],
  resolve: {
    alias: {
      "@r4/components": resolve(__dirname, "../../packages/components/src/index.ts"),
      "@r4/renderer": resolve(__dirname, "../../packages/renderer/src/index.ts"),
      '@': resolve(__dirname, 'src')
    },
  },
  clearScreen: false,
  server: {
    port: 1420,
    strictPort: true,
    host: host || "::",
    // 局域网用 电脑名.local 固定地址访问，不受 Wi-Fi 重新分配 IP 影响
    allowedHosts: [".local", "laptop-3urf1kv8", "laptop-3urf1kv8.local"],
    hmr: host
      ? {
          protocol: "ws",
          host,
          port: 1421,
        }
      : undefined,
    watch: {
      ignored: ["**/src-tauri/**"],
    },
  },
}));
