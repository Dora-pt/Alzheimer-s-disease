import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { onUnauthorized } from './services/api'
import { useAuthStore } from './stores/auth'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia).use(router)

// 统一 401 处理：清空内存令牌并回到登录页（带会话失效提示）
onUnauthorized(() => {
  const auth = useAuthStore(pinia)
  if (!auth.isLoggedIn) return
  auth.logout()
  void router.replace({ path: '/login', query: { expired: '1' } })
})

app.mount('#app')
