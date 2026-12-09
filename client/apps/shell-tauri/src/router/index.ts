import { createRouter, createWebHashHistory } from 'vue-router'
import type { Role } from '../stores/auth'
import { useAuthStore } from '../stores/auth'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('../views/Login.vue')
  },
  {
    path: '/',
    name: 'Layout',
    component: () => import('../views/MainLayout.vue'),
    meta: { requiresAuth: true },
    redirect: '/mmse',
    children: [
      {
        path: 'mmse',
        name: 'MmseForm',
        component: () => import('../views/MmseForm.vue'),
        meta: { title: '量表评估', subtitle: 'MMSE 简明精神状态检查' }
      },
      {
        path: 'bnt',
        name: 'BntTest',
        component: () => import('../views/BntTest.vue'),
        meta: { title: '图卡测试', subtitle: 'BNT 看图命名 · 刺激图卡计时' }
      }
    ]
  }
]

// Tauri 使用自定义协议加载页面，hash 路由避免深链接刷新 404
const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    return '/login'
  }
  if (to.path === '/login' && auth.isLoggedIn) {
    return '/mmse'
  }
  const roles = to.meta.roles as Role[] | undefined
  if (roles && roles.length > 0 && (!auth.role || !roles.includes(auth.role))) {
    return '/mmse'
  }
  return true
})

export default router
