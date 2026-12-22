<template>
  <div class="login-page">
    <section class="brand-panel">
      <header class="brand-top">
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
        <div class="brand-name">
          <strong>老年痴呆症量表输入系统</strong>
          <span>Cognitive Assessment</span>
        </div>
      </header>

      <div class="brand-copy">
        <p class="eyebrow">老年认知障碍 · 临床评估</p>
        <h1>让每一次评估<br />都准确、完整、可追溯</h1>
        <p class="lead">
          量表录入、图卡计时与作答留痕在同一处完成，数据本地加密暂存，联网后自动补传。
        </p>
      </div>

      <ul class="feature-list">
        <li>
          <span class="feature-dot" />
          <div>
            <strong>结构化量表</strong>
            <span>按纸质版式呈现，条目校验与条件逻辑自动执行</span>
          </div>
        </li>
        <li>
          <span class="feature-dot" />
          <div>
            <strong>图卡计时</strong>
            <span>全屏展示、限时提醒，操作事件独立记录</span>
          </div>
        </li>
        <li>
          <span class="feature-dot" />
          <div>
            <strong>数据留痕</strong>
            <span>身份证与手机号脱敏，作答版本可追溯</span>
          </div>
        </li>
      </ul>

      <footer class="brand-foot">
        <span>内部研究使用</span>
        <span class="foot-sep" />
        <span>v0.2.0</span>
      </footer>
    </section>

    <section class="form-panel">
      <form class="login-card" @submit.prevent="onSubmit">
        <template v-if="mode === 'login'">
          <p class="eyebrow">账号登录</p>
          <h2>欢迎回来</h2>
          <p class="card-sub">请使用已注册的评估账号进入工作台</p>

          <label class="field">
            <span class="field-label">用户名</span>
            <input
              v-model.trim="username"
              type="text"
              autocomplete="username"
              placeholder="请输入用户名"
            />
          </label>

          <label class="field">
            <span class="field-label">密码</span>
            <span class="password-box">
              <input
                v-model="password"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="current-password"
                placeholder="请输入密码"
              />
              <button
                type="button"
                class="reveal"
                :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                @click="showPassword = !showPassword"
              >
                {{ showPassword ? '隐藏' : '显示' }}
              </button>
            </span>
          </label>

          <div class="login-options">
            <label class="remember">
              <input v-model="remember" type="checkbox" :disabled="submitting" />
              <span>记住用户名</span>
            </label>
          </div>

          <p v-if="expired" class="form-error is-info" role="status">登录已失效，请重新登录。</p>
          <p v-if="notice" class="form-error is-info" role="status">{{ notice }}</p>
          <p v-if="error" class="form-error" role="alert">{{ error }}</p>

          <button type="submit" class="btn btn-primary btn-lg submit" :disabled="submitting">
            {{ submitting ? '登录中…' : '登 录' }}
          </button>

          <p class="switch-line">
            还没有账号？
            <button type="button" class="switch-link" :disabled="submitting" @click="switchMode('register')">
              立即注册
            </button>
          </p>

          <div class="entry-sep"><span>受试者 / 家属填写</span></div>
          <router-link to="/fill" class="btn btn-secondary btn-lg fill-entry">
            输入邀请码
          </router-link>
        </template>

        <template v-else>
          <p class="eyebrow">注册账号</p>
          <h2>创建评估账号</h2>
          <p class="card-sub">注册成功后返回登录页，使用新账号登录</p>

          <label class="field">
            <span class="field-label">用户名</span>
            <input
              v-model.trim="regUsername"
              type="text"
              autocomplete="username"
              maxlength="32"
              placeholder="3-32 位字母、数字或下划线"
            />
          </label>

          <label class="field">
            <span class="field-label">真实姓名（选填）</span>
            <input
              v-model.trim="regRealName"
              type="text"
              autocomplete="name"
              maxlength="64"
              placeholder="用于显示在工作台"
            />
          </label>

          <label class="field">
            <span class="field-label">所属中心<span class="req">*</span></span>
            <select v-model="regSiteCode" class="site-select" :disabled="sitesLoading || submitting">
              <option value="" disabled>
                {{ sitesLoading ? '正在加载中心…' : '请选择所属中心' }}
              </option>
              <option v-for="site in siteOptions" :key="site.siteCode" :value="site.siteCode">
                {{ site.siteName }}（{{ site.siteCode }}）
              </option>
            </select>
            <span v-if="sitesError" class="field-hint is-error">
              {{ sitesError }}
              <button type="button" class="inline-link" :disabled="sitesLoading" @click="loadSites">
                重新加载
              </button>
            </span>
            <span v-else class="field-hint">同一医院的医生选择同一中心，数据按中心共享</span>
          </label>

          <label class="field">
            <span class="field-label">密码</span>
            <span class="password-box">
              <input
                v-model="regPassword"
                :type="showRegPassword ? 'text' : 'password'"
                autocomplete="new-password"
                maxlength="64"
                placeholder="8-64 位密码"
              />
              <button
                type="button"
                class="reveal"
                :aria-label="showRegPassword ? '隐藏密码' : '显示密码'"
                @click="showRegPassword = !showRegPassword"
              >
                {{ showRegPassword ? '隐藏' : '显示' }}
              </button>
            </span>
          </label>

          <label class="field">
            <span class="field-label">确认密码</span>
            <input
              v-model="regConfirm"
              :type="showRegPassword ? 'text' : 'password'"
              autocomplete="new-password"
              maxlength="64"
              placeholder="请再次输入密码"
            />
          </label>

          <p v-if="error" class="form-error" role="alert">{{ error }}</p>

          <button type="submit" class="btn btn-primary btn-lg submit" :disabled="submitting">
            {{ submitting ? '注册中…' : '注 册' }}
          </button>

          <p class="switch-line">
            已有账号？
            <button type="button" class="switch-link" :disabled="submitting" @click="switchMode('login')">
              返回登录
            </button>
          </p>
        </template>
      </form>

      <p class="legal">数据仅用于临床研究，传输与存储均按脱敏要求处理</p>
    </section>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '../services/api'
import { authApi, siteApi } from '../services/endpoints'
import type { SiteOption } from '../services/types'
import { useAuthStore } from '../stores/auth'
import { describeError } from '../utils/format'

const REMEMBER_KEY = 'adscale.rememberedUsername'
const USERNAME_RE = /^[A-Za-z0-9_]{3,32}$/

const readRemembered = (): string => {
  try {
    return localStorage.getItem(REMEMBER_KEY) ?? ''
  } catch {
    return ''
  }
}

type Mode = 'login' | 'register'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const mode = ref<Mode>('login')
const username = ref(readRemembered())
const password = ref('')
const remember = ref(username.value !== '')
const showPassword = ref(false)
const error = ref('')
const notice = ref('')
const submitting = ref(false)
const expired = ref(route.query.expired === '1')

const regUsername = ref('')
const regRealName = ref('')
const regSiteCode = ref('')
const regPassword = ref('')
const regConfirm = ref('')
const showRegPassword = ref(false)

const siteOptions = ref<SiteOption[]>([])
const sitesLoading = ref(false)
const sitesError = ref('')
let sitesLoaded = false

const loadSites = async () => {
  if (sitesLoading.value) return
  sitesLoading.value = true
  sitesError.value = ''
  try {
    siteOptions.value = await siteApi.options()
    sitesLoaded = true
  } catch (err) {
    sitesError.value = describeError(err, '中心列表加载失败，请检查网络后重试')
  } finally {
    sitesLoading.value = false
  }
}

const switchMode = (next: Mode) => {
  mode.value = next
  error.value = ''
  notice.value = ''
  expired.value = false
  if (next === 'register' && !sitesLoaded && !sitesLoading.value) void loadSites()
}

const onSubmit = () => {
  if (mode.value === 'login') void onLogin()
  else void onRegister()
}

const onLogin = async () => {
  error.value = ''
  notice.value = ''
  expired.value = false
  if (!username.value || !password.value) {
    error.value = '请输入用户名和密码。'
    return
  }
  if (submitting.value) return
  submitting.value = true
  try {
    await auth.login(username.value, password.value)
    try {
      if (remember.value) localStorage.setItem(REMEMBER_KEY, username.value.trim())
      else localStorage.removeItem(REMEMBER_KEY)
    } catch {
      // 存储不可用时忽略：仅影响“记住用户名”
    }
    const redirect =
      typeof route.query.redirect === 'string' &&
      route.query.redirect.startsWith('/') &&
      !route.query.redirect.startsWith('//')
        ? route.query.redirect
        : '/subjects'
    await router.replace(redirect)
  } catch (err) {
    if (err instanceof ApiError && (err.status === 401 || err.code === 'AUTH_BAD_CREDENTIALS')) {
      error.value = '账号或密码错误，未注册请先注册'
    } else {
      error.value = describeError(err, '登录失败，请稍后重试')
    }
  } finally {
    submitting.value = false
  }
}

const onRegister = async () => {
  error.value = ''
  notice.value = ''
  expired.value = false
  const usernameValue = regUsername.value.trim()
  if (!USERNAME_RE.test(usernameValue)) {
    error.value = '用户名须为 3-32 位字母、数字或下划线。'
    return
  }
  if (!regSiteCode.value) {
    error.value = '请选择所属中心。'
    return
  }
  if (regPassword.value.length < 8 || regPassword.value.length > 64) {
    error.value = '密码长度须为 8-64 位。'
    return
  }
  if (regPassword.value !== regConfirm.value) {
    error.value = '两次输入的密码不一致。'
    return
  }
  if (submitting.value) return
  submitting.value = true
  try {
    const result = await authApi.register({
      username: usernameValue,
      password: regPassword.value,
      realName: regRealName.value.trim() || undefined,
      siteCode: regSiteCode.value
    })
    username.value = result.username
    password.value = ''
    remember.value = true
    regPassword.value = ''
    regConfirm.value = ''
    mode.value = 'login'
    notice.value = '注册成功，请使用新账号登录。'
  } catch (err) {
    error.value = describeError(err, '注册失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.login-page {
  display: grid;
  grid-template-columns: minmax(420px, 1.05fr) minmax(420px, 0.95fr);
  min-height: 100vh;
  background: var(--canvas);
}

/* ---------- 左侧品牌区 ---------- */
.brand-panel {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 44px clamp(36px, 5vw, 72px);
  overflow: hidden;
  color: #eaf5f3;
  background:
    radial-gradient(circle at 82% 12%, rgba(124, 201, 191, 0.22), transparent 42%),
    radial-gradient(circle at 10% 88%, rgba(124, 201, 191, 0.14), transparent 46%),
    linear-gradient(152deg, #073c38 0%, #0b4f4a 46%, #12766b 100%);
}

.brand-panel::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.1) 1px, transparent 1px);
  background-size: 26px 26px;
  mask-image: linear-gradient(180deg, rgba(0, 0, 0, 0.55), transparent 78%);
  pointer-events: none;
}

.brand-panel::after {
  content: '';
  position: absolute;
  right: -180px;
  bottom: -220px;
  width: 520px;
  height: 520px;
  border: 1px solid rgba(255, 255, 255, 0.16);
  border-radius: 50%;
  box-shadow: inset 0 0 0 48px rgba(255, 255, 255, 0.03);
  pointer-events: none;
}

.brand-top,
.brand-copy,
.feature-list,
.brand-foot {
  position: relative;
  z-index: 1;
}

.brand-top {
  display: flex;
  align-items: center;
  gap: 12px;
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.22);
  color: #b9ece4;
}

.brand-mark svg {
  width: 24px;
  height: 24px;
}

.brand-name {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.brand-name strong {
  font-size: 16px;
  letter-spacing: 0.04em;
}

.brand-name span {
  font-size: 11px;
  letter-spacing: 0.16em;
  text-transform: uppercase;
  color: rgba(234, 245, 243, 0.6);
}

.brand-copy {
  margin-top: auto;
  padding-top: 64px;
}

.brand-copy .eyebrow {
  color: #9fe0d6;
}

.brand-copy h1 {
  margin-top: 16px;
  font-family: var(--font-serif);
  font-size: clamp(30px, 3.4vw, 42px);
  font-weight: 700;
  line-height: 1.32;
  letter-spacing: 0.01em;
}

.brand-copy .lead {
  max-width: 30em;
  margin-top: 18px;
  color: rgba(234, 245, 243, 0.72);
  font-size: 14px;
  line-height: 1.8;
}

.feature-list {
  list-style: none;
  margin: 40px 0 0;
  padding: 0;
  display: grid;
  gap: 18px;
  max-width: 30em;
}

.feature-list li {
  display: flex;
  gap: 12px;
}

.feature-dot {
  flex: none;
  width: 8px;
  height: 8px;
  margin-top: 7px;
  border-radius: 50%;
  background: #7cc9bf;
  box-shadow: 0 0 0 4px rgba(124, 201, 191, 0.16);
}

.feature-list strong {
  display: block;
  font-size: 14px;
  font-weight: 600;
}

.feature-list span:last-child {
  display: block;
  margin-top: 2px;
  color: rgba(234, 245, 243, 0.62);
  font-size: 12.5px;
  line-height: 1.7;
}

.brand-foot {
  margin-top: auto;
  padding-top: 40px;
  display: flex;
  align-items: center;
  gap: 12px;
  color: rgba(234, 245, 243, 0.5);
  font-size: 12px;
  letter-spacing: 0.04em;
}

.foot-sep {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: rgba(234, 245, 243, 0.4);
}

/* ---------- 右侧表单区 ---------- */
.form-panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 26px;
  padding: 40px 24px;
}

.login-card {
  width: min(400px, 100%);
  padding: 40px 38px 32px;
  background: var(--paper);
  border: 1px solid #e4eae8;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-md);
}

.login-card h2 {
  margin-top: 10px;
  font-size: 26px;
  color: var(--ink-900);
}

.card-sub {
  margin-top: 6px;
  color: var(--ink-500);
  font-size: 13.5px;
}

.field {
  display: block;
  margin-top: 22px;
}

.field-label {
  display: block;
  margin-bottom: 7px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-700);
}

.field input,
.field .site-select {
  width: 100%;
  height: 44px;
  padding: 0 14px;
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  background: #fbfcfb;
  transition: border-color 0.15s ease, box-shadow 0.15s ease, background-color 0.15s ease;
}

.field .site-select {
  padding-right: 30px;
}

.field .req {
  margin-left: 2px;
  color: var(--danger);
}

.field input::placeholder {
  color: var(--ink-400);
}

.field input:focus,
.field .site-select:focus {
  outline: none;
  border-color: var(--brand-500);
  background: #fff;
  box-shadow: 0 0 0 3px rgba(20, 149, 138, 0.14);
}

.field .site-select:disabled {
  background: #f1f4f3;
  color: var(--ink-400);
}

.field-hint {
  display: block;
  margin-top: 2px;
  color: var(--ink-400);
  font-size: 12px;
  line-height: 1.5;
}

.field-hint.is-error {
  color: var(--danger);
}

.inline-link {
  margin-left: 4px;
  padding: 0;
  border: none;
  background: none;
  color: var(--brand-700);
  font-size: inherit;
  font-weight: 600;
  text-decoration: underline;
}

.password-box {
  position: relative;
  display: block;
}

.password-box input {
  padding-right: 62px;
}

.reveal {
  position: absolute;
  top: 50%;
  right: 6px;
  transform: translateY(-50%);
  height: 32px;
  padding: 0 10px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--brand-700);
  font-size: 12.5px;
  font-weight: 600;
}

.reveal:hover {
  background: var(--brand-50);
}

.form-error {
  margin-top: 16px;
  padding: 10px 12px;
  border: 1px solid #fbd5d2;
  border-radius: 8px;
  background: var(--danger-bg);
  color: var(--danger);
  font-size: 13px;
}

.form-error.is-info {
  margin-top: 22px;
  border-color: #cfe6e1;
  background: var(--brand-50);
  color: var(--brand-800);
}

.login-options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 16px;
}

.remember {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--ink-500);
  font-size: 13px;
  cursor: pointer;
  user-select: none;
}

.remember input {
  width: 15px;
  height: 15px;
  accent-color: var(--brand-600);
}

.submit {
  width: 100%;
  margin-top: 22px;
  letter-spacing: 0.3em;
  text-indent: 0.3em;
}

.entry-sep {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 22px 0 14px;
  color: var(--ink-400);
  font-size: 12px;
}

.entry-sep::before,
.entry-sep::after {
  content: '';
  flex: 1;
  height: 1px;
  background: var(--line);
}

.fill-entry {
  width: 100%;
  text-decoration: none;
}

.switch-line {
  margin-top: 16px;
  color: var(--ink-500);
  font-size: 13px;
  text-align: center;
}

.switch-link {
  padding: 0;
  border: none;
  background: none;
  color: var(--brand-700);
  font-size: inherit;
  font-weight: 600;
  cursor: pointer;
}

.switch-link:hover {
  text-decoration: underline;
}

.switch-link:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.legal {
  color: var(--ink-400);
  font-size: 12px;
  text-align: center;
}

@media (max-width: 900px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .brand-panel {
    display: none;
  }

  .form-panel {
    min-height: 100vh;
  }
}
</style>
