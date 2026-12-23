const LAST_ROUTE_KEY = 'adscale.ui.lastRoute'
const LAST_ROUTE_TTL_MS = 2 * 60 * 60 * 1000

const isSafePath = (path: unknown): path is string =>
  typeof path === 'string' &&
  path.startsWith('/') &&
  !path.startsWith('//') &&
  !path.startsWith('/login') &&
  !path.startsWith('/fill')

export const readLastRoute = (): string | null => {
  try {
    const raw = localStorage.getItem(LAST_ROUTE_KEY)
    if (!raw) return null
    const data = JSON.parse(raw) as { path?: unknown; savedAt?: unknown }
    if (!isSafePath(data.path) || typeof data.savedAt !== 'number') return null
    if (Date.now() - data.savedAt >= LAST_ROUTE_TTL_MS) return null
    return data.path
  } catch {
    return null
  }
}

export const saveLastRoute = (path: string): void => {
  if (!isSafePath(path)) return
  try {
    localStorage.setItem(LAST_ROUTE_KEY, JSON.stringify({ path, savedAt: Date.now() }))
  } catch {
    // 存储不可用时仅不记忆上次页面
  }
}
