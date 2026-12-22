import { defineStore } from 'pinia'
import { setAuthToken } from '../services/api'
import { authApi } from '../services/endpoints'
import type { MeProfile, Role } from '../services/types'

export type { Role }

const ROLE_PRIORITY: Role[] = ['ADMIN', 'ASSESSOR']

const knownRoles = (roles: string[]): Role[] =>
  roles.filter((role): role is Role => role === 'ADMIN' || role === 'ASSESSOR')

// 访问令牌只驻留内存，不写 localStorage/配置文件；
// 刷新令牌后续经 Tauri safeStorage（Windows DPAPI）加密持久化。
export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: null as string | null,
    username: '',
    realName: null as string | null,
    roles: [] as Role[],
    siteId: null as string | null,
    siteCode: null as string | null,
    siteName: null as string | null
  }),
  actions: {
    async login(username: string, password: string, siteCode: string) {
      const result = await authApi.login(username.trim(), password, siteCode)
      this.token = result.token
      this.username = result.username
      this.realName = result.realName
      this.roles = knownRoles(result.roles)
      this.siteId = result.siteId
      this.siteCode = result.siteCode
      this.siteName = result.siteName
      setAuthToken(result.token)
    },
    applyProfile(profile: MeProfile) {
      this.username = profile.username
      this.realName = profile.realName
      this.roles = knownRoles(profile.roles)
      this.siteId = profile.siteId
      this.siteCode = profile.siteCode
      this.siteName = profile.siteName
    },
    logout() {
      this.$reset()
      setAuthToken(null)
    }
  },
  getters: {
    isLoggedIn: (state) => !!state.token,
    role(state): Role | null {
      return ROLE_PRIORITY.find((role) => state.roles.includes(role)) ?? null
    },
    isAdmin(): boolean {
      return this.role === 'ADMIN'
    },
    displayName: (state) => state.realName || state.username || '未知用户',
    siteLabel: (state) => state.siteName || state.siteCode || ''
  }
})
