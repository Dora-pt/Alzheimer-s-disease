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
    host: host || false,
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
