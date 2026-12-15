<template>
  <div class="shell">
    <aside class="sidebar">
      <div class="brand">
        <span class="brand-mark">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path
              d="M3 12h4l2-5 4 10 2-5h6"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </span>
        <div class="brand-text">
          <strong>老年痴呆症<br />量表输入系统</strong>
          <span>Clinical Assessment</span>
        </div>
      </div>

      <nav class="nav">
        <p class="nav-label">评估工作</p>

        <router-link to="/subjects" class="nav-item">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <circle cx="9" cy="8" r="3.2" />
            <path d="M3 19c0-3 2.7-5 6-5s6 2 6 5" />
            <path d="M16 11.2a3 3 0 1 0-1.6-5.6" />
            <path d="M17 14.3c2.4.4 4 2.2 4 4.7" />
          </svg>
          <span class="nav-text">受试者</span>
          <span class="nav-tag">主档</span>
        </router-link>

        <router-link to="/bnt" class="nav-item">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <rect x="2.5" y="4.5" width="19" height="15" rx="2.5" />
            <circle cx="8.5" cy="10" r="1.5" />
            <path d="M3 16.5l5-4.5 4 3.5 3-2.5 6 4.5" />
          </svg>
          <span class="nav-text">图卡测试</span>
          <span class="nav-tag">BNT</span>
        </router-link>

        <router-link to="/fill" class="nav-item">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M4 7h16v3.5a1.5 1.5 0 0 0 0 3V17H4v-3.5a1.5 1.5 0 0 0 0-3V7z" />
            <path d="M12 10v4" />
          </svg>
          <span class="nav-text">邀请码填写</span>
          <span class="nav-tag">公开</span>
        </router-link>
      </nav>

      <div class="sidebar-foot">
        <div class="user">
          <span class="avatar">{{ auth.displayName.slice(0, 1) }}</span>
          <div class="user-text">
            <strong>{{ auth.displayName }}</strong>
            <span>{{ roleLabel }}<template v-if="siteLabel"> · {{ siteLabel }}</template></span>
          </div>
        </div>
        <button type="button" class="logout" aria-label="退出登录" @click="onLogout">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3" />
            <path d="M10 17l-5-5 5-5M5 12h10" />
          </svg>
        </button>
      </div>
    </aside>

    <div class="main">
      <header class="topbar">
        <div class="topbar-title">
          <p class="crumb">评估工作 <span>/</span> {{ pageTitle }}</p>
          <h1>{{ pageTitle }}</h1>
        </div>
        <div class="topbar-side">
          <span class="status-pill" :class="online ? 'is-online' : 'is-offline'">
            <i class="status-dot" />
            {{ online ? '在线' : '离线 · 草稿本地暂存' }}
          </span>
          <span class="today">{{ today }}</span>
        </div>
      </header>

      <main class="content">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useOnline } from '../composables/useOnline'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const { online } = useOnline()

const pageTitle = computed(() => (route.meta.title as string | undefined) ?? '受试者')
const roleLabel = computed(() => (auth.isAdmin ? '管理员' : '评估者'))
const siteLabel = computed(() => (auth.siteId ? `中心 ${auth.siteId.slice(0, 8)}` : ''))

const today = new Date().toLocaleDateString('zh-CN', {
  month: 'long',
  day: 'numeric',
  weekday: 'long'
})

const onLogout = () => {
  auth.logout()
  router.push('/login')
}
</script>

<style scoped>
.shell {
  display: flex;
  height: 100vh;
  overflow: hidden;
}

/* ---------- 侧边栏 ---------- */
.sidebar {
  position: relative;
  flex: none;
  display: flex;
  flex-direction: column;
  width: 244px;
  padding: 22px 16px 18px;
  color: #dcefec;
  background:
    radial-gradient(circle at 0% 0%, rgba(124, 201, 191, 0.16), transparent 45%),
    linear-gradient(180deg, #073c38 0%, #0a4743 100%);
}

.brand {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 0 6px 22px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.09);
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border-radius: 11px;
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.18);
  color: #b9ece4;
}

.brand-mark svg {
  width: 22px;
  height: 22px;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.brand-text strong {
  font-size: 14.5px;
  letter-spacing: 0.03em;
}

.brand-text span {
  font-size: 10px;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: rgba(220, 239, 236, 0.5);
}

.nav {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding-top: 20px;
}

.nav-label {
  padding: 0 10px 8px;
  font-size: 11px;
  letter-spacing: 0.14em;
  color: rgba(220, 239, 236, 0.42);
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 11px;
  height: 42px;
  padding: 0 12px;
  border-radius: 9px;
  color: rgba(220, 239, 236, 0.78);
  font-size: 14px;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.nav-item svg {
  flex: none;
  width: 19px;
  height: 19px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.6;
  stroke-linecap: round;
  stroke-linejoin: round;
  opacity: 0.85;
}

.nav-item:hover {
  background: rgba(255, 255, 255, 0.06);
  color: #fff;
}

.nav-item.router-link-active {
  background: rgba(255, 255, 255, 0.11);
  color: #fff;
  font-weight: 600;
}

.nav-item.router-link-active::before {
  content: '';
  position: absolute;
  left: -16px;
  top: 11px;
  bottom: 11px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--brand-300);
}

.nav-item.router-link-active svg {
  color: #9fe0d6;
  opacity: 1;
}

.nav-text {
  flex: 1;
}

.nav-tag {
  font-size: 10px;
  letter-spacing: 0.06em;
  padding: 2px 6px;
  border-radius: 5px;
  background: rgba(255, 255, 255, 0.08);
  color: rgba(220, 239, 236, 0.6);
  font-weight: 500;
}

.sidebar-foot {
  margin-top: auto;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 6px 0;
  border-top: 1px solid rgba(255, 255, 255, 0.09);
}

.user {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex: 1;
}

.avatar {
  flex: none;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: rgba(124, 201, 191, 0.2);
  border: 1px solid rgba(124, 201, 191, 0.35);
  color: #cfeee9;
  font-size: 13px;
  font-weight: 600;
}

.user-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.3;
}

.user-text strong {
  font-size: 13px;
  font-weight: 600;
}

.user-text span {
  font-size: 11px;
  color: rgba(220, 239, 236, 0.5);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.logout {
  flex: none;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: rgba(220, 239, 236, 0.6);
  transition: background-color 0.15s ease, color 0.15s ease;
}

.logout:hover {
  background: rgba(255, 255, 255, 0.08);
  color: #fff;
}

.logout svg {
  width: 18px;
  height: 18px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.7;
  stroke-linecap: round;
  stroke-linejoin: round;
}

/* ---------- 主区域 ---------- */
.main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: var(--canvas);
}

.topbar {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding: 20px 32px;
  background: rgba(255, 255, 255, 0.72);
  border-bottom: 1px solid var(--line);
  backdrop-filter: blur(8px);
}

.crumb {
  color: var(--ink-400);
  font-size: 12px;
  letter-spacing: 0.02em;
}

.crumb span {
  margin: 0 5px;
  color: var(--line-strong);
}

.topbar h1 {
  margin-top: 3px;
  font-size: 19px;
  color: var(--ink-900);
}

.topbar-side {
  display: flex;
  align-items: center;
  gap: 18px;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 28px;
  padding: 0 12px;
  border: 1px solid #e6dcc7;
  border-radius: 99px;
  background: #fbf7ee;
  color: #8a5a12;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.status-pill.is-online {
  border-color: #bfe3d8;
  background: #eef9f5;
  color: var(--success);
}

.status-pill.is-online .status-dot {
  background: var(--success);
  box-shadow: 0 0 0 3px rgba(14, 124, 102, 0.16);
}

.status-pill.is-offline {
  border-color: #e6dcc7;
  background: #fbf7ee;
  color: #8a5a12;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #d99b33;
  box-shadow: 0 0 0 3px rgba(217, 155, 51, 0.18);
}

.today {
  color: var(--ink-400);
  font-size: 12.5px;
}

.content {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 28px 32px 56px;
}

.content > :deep(*) {
  max-width: 1180px;
  margin-left: auto;
  margin-right: auto;
}

@media (max-width: 1080px) {
  .sidebar {
    width: 208px;
  }
  .content {
    padding: 24px 24px 48px;
  }
  .topbar {
    padding: 18px 24px;
  }
  .nav-tag {
    display: none;
  }
}

@media (max-width: 860px) {
  .sidebar {
    width: 76px;
    padding: 20px 12px 16px;
  }
  .brand {
    justify-content: center;
    padding-bottom: 18px;
  }
  .brand-text,
  .nav-label,
  .nav-text,
  .user-text {
    display: none;
  }
  .nav-item {
    justify-content: center;
    padding: 0;
  }
  .nav-item.router-link-active::before {
    left: -12px;
  }
  .sidebar-foot {
    flex-direction: column;
  }
  .user {
    flex: none;
  }
}
</style>
