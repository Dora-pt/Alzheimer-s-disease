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

        <router-link to="/stats" class="nav-item">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M4 20h16" />
            <path d="M7 20v-7M12 20V6M17 20v-10" />
          </svg>
          <span class="nav-text">统计报表</span>
          <span class="nav-tag">汇总</span>
        </router-link>

        <template v-if="auth.isAdmin">
          <p class="nav-label nav-label-gap">系统管理</p>
          <router-link to="/sites" class="nav-item">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M4 20V9l8-5 8 5v11" />
              <path d="M9 20v-5h6v5" />
              <path d="M12 7.5v3M10.5 9h3" />
            </svg>
            <span class="nav-text">中心管理</span>
            <span class="nav-tag">多院</span>
          </router-link>
        </template>
      </nav>

      <div class="sidebar-foot">
        <router-link to="/profile" class="user" title="个人中心">
          <span class="avatar">{{ auth.displayName.slice(0, 1) }}</span>
          <div class="user-text">
            <strong>{{ auth.displayName }}</strong>
            <span>{{ roleLabel }}<template v-if="siteLabel"> · {{ siteLabel }}</template></span>
          </div>
        </router-link>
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
          <p class="crumb">{{ crumbGroup }} <span>/</span> {{ pageTitle }}</p>
          <h1>{{ pageTitle }}</h1>
        </div>
        <div class="topbar-side">
          <span class="site-pill" :title="`当前工作中心：${siteLabel || '未绑定中心'}`">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M4 20V9l8-5 8 5v11" />
              <path d="M9 20v-5h6v5" />
              <path d="M12 7.5v3M10.5 9h3" />
            </svg>
            <span class="site-name">{{ siteLabel || '未绑定中心' }}</span>
            <em v-if="auth.siteCode">{{ auth.siteCode }}</em>
          </span>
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
const crumbGroup = computed(() => (route.meta.group as string | undefined) ?? '评估工作')
const roleLabel = computed(() => (auth.isAdmin ? '管理员' : '评估者'))
const siteLabel = computed(() => auth.siteLabel)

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

.nav-label-gap {
  margin-top: 14px;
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
  padding: 4px 6px;
  margin: -4px -6px;
  border-radius: 9px;
  transition: background-color 0.15s ease;
}

.user:hover,
.user.router-link-active {
  background: rgba(255, 255, 255, 0.08);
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

.site-pill {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 28px;
  padding: 0 12px;
  border: 1px solid var(--brand-300);
  border-radius: 99px;
  background: var(--brand-50);
  color: var(--brand-800);
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
}

.site-pill svg {
  width: 14px;
  height: 14px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.7;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.site-pill em {
  padding: 1px 6px;
  border-radius: 99px;
  background: #fff;
  border: 1px solid var(--brand-300);
  color: var(--brand-700);
  font-style: normal;
  font-size: 11px;
  font-weight: 600;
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
  .topbar {
    flex-wrap: wrap;
    gap: 8px 16px;
    padding: 14px 20px;
  }
  .topbar-title {
    min-width: 0;
  }
  .crumb {
    word-break: keep-all;
  }
  .topbar-side {
    flex-wrap: wrap;
    gap: 8px 12px;
  }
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

@media (max-width: 640px) {
  .sidebar {
    width: 62px;
    padding: 16px 8px 12px;
  }
  .brand {
    padding-bottom: 14px;
  }
  .brand-mark {
    width: 34px;
    height: 34px;
  }
  .nav {
    padding-top: 14px;
  }
  .nav-item.router-link-active::before {
    left: -8px;
  }
  .topbar {
    padding: 12px 14px;
  }
  .topbar h1 {
    font-size: 17px;
    white-space: nowrap;
  }
  .today {
    display: none;
  }
  .content {
    padding: 16px 14px 40px;
  }
}
</style>
