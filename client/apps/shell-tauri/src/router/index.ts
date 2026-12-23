import { createRouter, createWebHashHistory } from 'vue-router'
import type { Role } from '../stores/auth'
import { useAuthStore } from '../stores/auth'
import { readLastRoute, saveLastRoute } from '../utils/lastRoute'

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
        path: 'stats',
        name: 'Stats',
        component: () => import('../views/StatsView.vue'),
        meta: { title: '统计报表', subtitle: '例数 · 完成率 · 分段分布' }
      },
      {
        path: 'sites',
        name: 'Sites',
        component: () => import('../views/SitesView.vue'),
        meta: { title: '中心管理', subtitle: '医院中心 · 启停维护', roles: ['ADMIN'], group: '系统管理' }
      },
      {
        path: 'profile',
        name: 'Profile',
        component: () => import('../views/ProfileView.vue'),
        meta: { title: '个人中心', subtitle: '账号信息 · 修改密码', group: '账号' }
      }
    ]
  }
]

// Tauri 使用自定义协议加载页面，hash 路由避免深链接刷新 404
const router = createRouter({
  history: createWebHashHistory(),
  routes
})

let initialNavigation = true

router.beforeEach((to) => {
  const auth = useAuthStore()
  const first = initialNavigation
  initialNavigation = false
  if (auth.isLoggedIn && auth.isSessionExpired()) {
    auth.logout()
    return { path: '/login', query: { expired: '1' } }
  }
  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    const query: Record<string, string> = {}
    if (to.fullPath && to.fullPath !== '/') query.redirect = to.fullPath
    if (auth.restoreExpired) query.expired = '1'
    return { path: '/login', query }
  }
  if (to.path === '/login' && auth.isLoggedIn) {
    if (first) {
      const last = readLastRoute()
      if (last) return last
    }
    return '/subjects'
  }
  if (first && auth.isLoggedIn && to.path === '/subjects') {
    const last = readLastRoute()
    if (last && last !== '/subjects') return last
  }
  const roles = to.meta.roles as Role[] | undefined
  if (roles && roles.length > 0 && (!auth.role || !roles.includes(auth.role))) {
    return '/subjects'
  }
  return true
})

router.afterEach((to) => {
  if (!to.meta.requiresAuth) return
  const auth = useAuthStore()
  if (!auth.isLoggedIn) return
  saveLastRoute(to.fullPath)
})

export default router
