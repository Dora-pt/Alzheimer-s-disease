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
    // P-07 填写模式：公开页，无导航，凭邀请码进入
    path: '/fill',
    name: 'FillEntry',
    component: () => import('../views/FillEntryView.vue'),
    meta: { title: '邀请码填写' }
  },
  {
    path: '/mmse',
    redirect: '/subjects'
  },
  {
    path: '/',
    name: 'Layout',
    component: () => import('../views/MainLayout.vue'),
    meta: { requiresAuth: true },
    redirect: '/subjects',
    children: [
      {
        path: 'subjects',
        name: 'Subjects',
        component: () => import('../views/SubjectsView.vue'),
        meta: { title: '受试者', subtitle: '受试者主档 · 检索与新建' }
      },
      {
        path: 'subjects/:id',
        name: 'SubjectDetail',
        component: () => import('../views/SubjectDetailView.vue'),
        meta: { title: '受试者详情', subtitle: '访视 · 量表 · 邀请码' }
      },
      {
        path: 'assessments/:id',
        name: 'AssessmentForm',
        component: () => import('../views/AssessmentFormView.vue'),
        meta: { title: '量表录入', subtitle: '量表作答 · 自动保存' }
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
    const redirect = to.fullPath && to.fullPath !== '/' ? { redirect: to.fullPath } : undefined
    return { path: '/login', query: redirect }
  }
  if (to.path === '/login' && auth.isLoggedIn) {
    return '/subjects'
  }
  const roles = to.meta.roles as Role[] | undefined
  if (roles && roles.length > 0 && (!auth.role || !roles.includes(auth.role))) {
    return '/subjects'
  }
  return true
})

export default router
