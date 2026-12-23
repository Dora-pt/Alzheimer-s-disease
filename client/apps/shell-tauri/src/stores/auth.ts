import { defineStore } from 'pinia'
import { setAuthToken } from '../services/api'
import { authApi } from '../services/endpoints'
import type { MeProfile, Role } from '../services/types'

export type { Role }

const ROLE_PRIORITY: Role[] = ['ADMIN', 'ASSESSOR']
const SESSION_KEY = 'adscale.auth.session'
const IDLE_MS = 2 * 60 * 60 * 1000
const TOUCH_INTERVAL_MS = 60 * 1000

const knownRoles = (roles: string[]): Role[] =>
  roles.filter((role): role is Role => role === 'ADMIN' || role === 'ASSESSOR')

type SessionSnapshot = {
  token: string
  username: string
  realName: string | null
  roles: Role[]
  siteId: string | null
  siteCode: string | null
  siteName: string | null
  lastActiveAt: number
  expiresAt: number
}

const readJwtExp = (token: string): number | null => {
  const parts = token.split('.')
  if (parts.length !== 3) return null
  try {
    const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/')
    const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4)
    const payload = JSON.parse(atob(padded)) as { exp?: unknown }
    return typeof payload.exp === 'number' && Number.isFinite(payload.exp)
      ? payload.exp * 1000
      : null
  } catch {
    return null
  }
}

const readSnapshot = (): SessionSnapshot | null => {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY)
    if (!raw) return null
    const data = JSON.parse(raw) as Partial<SessionSnapshot> | null
    if (!data || typeof data.token !== 'string' || !data.token) return null
    return {
      token: data.token,
      username: typeof data.username === 'string' ? data.username : '',
      realName: typeof data.realName === 'string' ? data.realName : null,
      roles: Array.isArray(data.roles) ? knownRoles(data.roles as string[]) : [],
      siteId: typeof data.siteId === 'string' ? data.siteId : null,
      siteCode: typeof data.siteCode === 'string' ? data.siteCode : null,
      siteName: typeof data.siteName === 'string' ? data.siteName : null,
      lastActiveAt: typeof data.lastActiveAt === 'number' ? data.lastActiveAt : 0,
      expiresAt: typeof data.expiresAt === 'number' ? data.expiresAt : 0
    }
  } catch {
    return null
  }
}

const clearSnapshot = () => {
  try {
    sessionStorage.removeItem(SESSION_KEY)
  } catch {
    // sessionStorage 不可用时忽略：会话仅在内存中存续
  }
}

// 会话保存在 sessionStorage（仅当前标签页，刷新可恢复、关闭标签页即清除），
// 不写 localStorage/配置文件；令牌另有 JWT 过期时间，空闲超过 2 小时需重新登录。
export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: null as string | null,
    username: '',
    realName: null as string | null,
    roles: [] as Role[],
    siteId: null as string | null,
    siteCode: null as string | null,
    siteName: null as string | null,
    lastActiveAt: 0,
    expiresAt: 0,
    restoreExpired: false
  }),
  actions: {
    persist() {
      if (!this.token) return
      const snapshot: SessionSnapshot = {
        token: this.token,
        username: this.username,
        realName: this.realName,
        roles: this.roles,
        siteId: this.siteId,
        siteCode: this.siteCode,
        siteName: this.siteName,
        lastActiveAt: this.lastActiveAt,
        expiresAt: this.expiresAt
      }
      try {
        sessionStorage.setItem(SESSION_KEY, JSON.stringify(snapshot))
      } catch {
        // sessionStorage 不可用时忽略：刷新后需重新登录
      }
    },
    async login(username: string, password: string, siteCode: string) {
      const result = await authApi.login(username.trim(), password, siteCode)
      this.token = result.token
      this.username = result.username
      this.realName = result.realName
      this.roles = knownRoles(result.roles)
      this.siteId = result.siteId
      this.siteCode = result.siteCode
      this.siteName = result.siteName
      this.lastActiveAt = Date.now()
      this.expiresAt = readJwtExp(result.token) ?? Date.now() + 24 * 60 * 60 * 1000
      this.restoreExpired = false
      setAuthToken(result.token)
      this.persist()
    },
    applyProfile(profile: MeProfile) {
      this.username = profile.username
      this.realName = profile.realName
      this.roles = knownRoles(profile.roles)
      this.siteId = profile.siteId
      this.siteCode = profile.siteCode
      this.siteName = profile.siteName
      this.persist()
    },
    restoreSession(): boolean {
      const snapshot = readSnapshot()
      if (!snapshot) return false
      const now = Date.now()
      const expiresAt = snapshot.expiresAt || readJwtExp(snapshot.token) || 0
      if (!expiresAt || now >= expiresAt || now - snapshot.lastActiveAt >= IDLE_MS) {
        clearSnapshot()
        this.restoreExpired = true
        return false
      }
      this.token = snapshot.token
      this.username = snapshot.username
      this.realName = snapshot.realName
      this.roles = snapshot.roles
      this.siteId = snapshot.siteId
      this.siteCode = snapshot.siteCode
      this.siteName = snapshot.siteName
      this.lastActiveAt = snapshot.lastActiveAt
      this.expiresAt = expiresAt
      setAuthToken(snapshot.token)
      return true
    },
    isSessionExpired(): boolean {
      if (!this.token) return false
      const now = Date.now()
      return now >= this.expiresAt || now - this.lastActiveAt >= IDLE_MS
    },
    touchActivity() {
      if (!this.token) return
      const now = Date.now()
      if (now - this.lastActiveAt < TOUCH_INTERVAL_MS) return
      if (this.isSessionExpired()) return
      this.lastActiveAt = now
      this.persist()
    },
    logout() {
      clearSnapshot()
      this.$reset()
      this.restoreExpired = false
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
