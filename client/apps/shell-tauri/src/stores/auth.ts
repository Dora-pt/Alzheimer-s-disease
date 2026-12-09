import { defineStore } from 'pinia'

export type Role = 'ADMIN' | 'ASSESSOR'

// 访问令牌只驻留内存，不写 localStorage/配置文件；
// 刷新令牌后续经 Tauri safeStorage（Windows DPAPI）加密持久化。
export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: null as string | null,
    role: null as Role | null,
    siteId: null as string | null
  }),
  actions: {
    login(payload: { token: string; role?: Role; siteId?: string }) {
      this.token = payload.token
      this.role = payload.role ?? 'ASSESSOR'
      this.siteId = payload.siteId ?? null
    },
    logout() {
      this.token = null
      this.role = null
      this.siteId = null
    }
  },
  getters: {
    isLoggedIn: (state) => !!state.token
  }
})
