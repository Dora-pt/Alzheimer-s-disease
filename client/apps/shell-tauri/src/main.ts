import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { onUnauthorized } from './services/api'
import { useAuthStore } from './stores/auth'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)

const auth = useAuthStore(pinia)

// 统一 401 处理：清空会话并回到登录页（带会话失效提示）
onUnauthorized(() => {
  if (!auth.isLoggedIn) return
  auth.logout()
  void router.replace({ path: '/login', query: { expired: '1' } })
})

// 长时间空闲或令牌过期后自动登出，要求重新登录
const expireIfNeeded = (): boolean => {
  if (!auth.isLoggedIn) return false
  if (!auth.isSessionExpired()) return false
  auth.logout()
  void router.replace({ path: '/login', query: { expired: '1' } })
  return true
}

const onActivity = () => {
  if (expireIfNeeded()) return
  auth.touchActivity()
}

const bootstrap = async () => {
  await auth.restoreSession()
  app.use(router)
  window.addEventListener('pointerdown', onActivity, { passive: true })
  window.addEventListener('keydown', onActivity)
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) expireIfNeeded()
  })
  window.setInterval(expireIfNeeded, 30_000)
  app.mount('#app')
}

void bootstrap()
