<template>
  <div class="profile-page">
    <header class="page-head">
      <div>
        <p class="eyebrow">账号</p>
        <h2>个人中心</h2>
        <p class="head-sub">查看账号资料与所属中心，修改登录密码</p>
      </div>
    </header>

    <div v-if="loadError" class="alert alert-danger" role="alert">{{ loadError }}</div>

    <div class="profile-grid">
      <section class="panel info-panel">
        <div class="identity">
          <span class="avatar-lg">{{ auth.displayName.slice(0, 1) }}</span>
          <div class="identity-text">
            <h3>{{ auth.displayName }}</h3>
            <div class="identity-tags">
              <span class="chip">{{ roleLabel }}</span>
              <span v-if="profile?.siteName" class="chip chip-muted">{{ profile.siteName }}</span>
            </div>
          </div>
        </div>

        <dl class="info-list">
          <div>
            <dt>用户名</dt>
            <dd class="mono">{{ profile?.username || auth.username || '—' }}</dd>
          </div>
          <div>
            <dt>真实姓名</dt>
            <dd>{{ profile?.realName || '未填写' }}</dd>
          </div>
          <div>
            <dt>账号角色</dt>
            <dd>{{ roleLabel }}</dd>
          </div>
          <div>
            <dt>所属中心</dt>
            <dd>
              {{ profile?.siteName || '—' }}
              <span v-if="profile?.siteCode" class="mono muted">（{{ profile.siteCode }}）</span>
            </dd>
          </div>
          <div>
            <dt>最近登录</dt>
            <dd>{{ formatDateTime(profile?.lastLoginAt) }}</dd>
          </div>
        </dl>

        <p v-if="loading" class="hint-line">正在加载账号资料…</p>
      </section>

      <section class="panel">
        <h3 class="panel-title">修改登录密码</h3>
        <p class="hint-line">密码长度 8-64 位；修改后请使用新密码登录</p>

        <form class="password-form" @submit.prevent="onChangePassword">
          <label class="field">
            <span class="field-label">原密码<span class="req">*</span></span>
            <input
              v-model="oldPassword"
              class="input"
              :type="showPasswords ? 'text' : 'password'"
              autocomplete="current-password"
              maxlength="64"
              placeholder="请输入当前密码"
            />
          </label>
          <label class="field">
            <span class="field-label">新密码<span class="req">*</span></span>
            <input
              v-model="newPassword"
              class="input"
              :type="showPasswords ? 'text' : 'password'"
              autocomplete="new-password"
              maxlength="64"
              placeholder="8-64 位新密码"
            />
          </label>
          <label class="field">
            <span class="field-label">确认新密码<span class="req">*</span></span>
            <input
              v-model="confirmPassword"
              class="input"
              :type="showPasswords ? 'text' : 'password'"
              autocomplete="new-password"
              maxlength="64"
              placeholder="请再次输入新密码"
            />
          </label>

          <label class="show-toggle">
            <input v-model="showPasswords" type="checkbox" :disabled="submitting" />
            <span>显示密码</span>
          </label>

          <p v-if="formError" class="alert alert-danger" role="alert">{{ formError }}</p>
          <p v-if="formNotice" class="alert alert-success" role="status">{{ formNotice }}</p>

          <div class="form-actions">
            <button
              type="button"
              class="btn btn-secondary"
              :disabled="submitting"
              @click="resetForm"
            >
              重置
            </button>
            <button type="submit" class="btn btn-primary" :disabled="submitting">
              {{ submitting ? '提交中…' : '确认修改' }}
            </button>
          </div>
        </form>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { authApi } from '../services/endpoints'
import type { MeProfile } from '../services/types'
import { useAuthStore } from '../stores/auth'
import { describeError, formatDateTime } from '../utils/format'

const auth = useAuthStore()
const profile = ref<MeProfile | null>(null)
const loading = ref(false)
const loadError = ref('')

const roleLabel = computed(() => {
  const roles = profile.value?.roles ?? auth.roles
  if (roles.includes('ADMIN')) return '管理员'
  if (roles.includes('ASSESSOR')) return '评估者'
  return '未知角色'
})

const loadProfile = async () => {
  loading.value = true
  loadError.value = ''
  try {
    const result = await authApi.me()
    profile.value = result
    auth.applyProfile(result)
  } catch (err) {
    loadError.value = describeError(err, '加载账号资料失败')
  } finally {
    loading.value = false
  }
}

onMounted(() => void loadProfile())

const oldPassword = ref('')
const newPassword = ref('')
const confirmPassword = ref('')
const showPasswords = ref(false)
const submitting = ref(false)
const formError = ref('')
const formNotice = ref('')

const resetForm = () => {
  oldPassword.value = ''
  newPassword.value = ''
  confirmPassword.value = ''
  formError.value = ''
  formNotice.value = ''
}

const onChangePassword = async () => {
  formError.value = ''
  formNotice.value = ''
  if (!oldPassword.value) {
    formError.value = '请输入原密码。'
    return
  }
  if (newPassword.value.length < 8 || newPassword.value.length > 64) {
    formError.value = '新密码长度须为 8-64 位。'
    return
  }
  if (newPassword.value !== confirmPassword.value) {
    formError.value = '两次输入的新密码不一致。'
    return
  }
  if (submitting.value) return
  submitting.value = true
  try {
    await authApi.changePassword({
      oldPassword: oldPassword.value,
      newPassword: newPassword.value
    })
    oldPassword.value = ''
    newPassword.value = ''
    confirmPassword.value = ''
    formNotice.value = '密码已修改，下次登录请使用新密码。'
  } catch (err) {
    formError.value = describeError(err, '修改密码失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.profile-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 20px;
  align-items: start;
}

.identity {
  display: flex;
  align-items: center;
  gap: 14px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--line);
}

.avatar-lg {
  flex: none;
  display: grid;
  place-items: center;
  width: 54px;
  height: 54px;
  border-radius: 50%;
  background: var(--brand-100);
  border: 1px solid var(--brand-300);
  color: var(--brand-800);
  font-size: 20px;
  font-weight: 650;
}

.identity-text h3 {
  font-size: 18px;
  color: var(--ink-900);
}

.identity-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}

.info-list {
  margin: 16px 0 0;
  display: flex;
  flex-direction: column;
}

.info-list > div {
  display: grid;
  grid-template-columns: 96px minmax(0, 1fr);
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid #edf1ef;
}

.info-list > div:last-child {
  border-bottom: none;
}

.info-list dt {
  color: var(--ink-500);
  font-size: 13px;
}

.info-list dd {
  margin: 0;
  font-size: 13.5px;
  color: var(--ink-900);
  word-break: break-all;
}

.mono {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12.5px;
  color: var(--ink-700);
}

.muted {
  color: var(--ink-400);
}

.hint-line {
  margin-bottom: 12px;
  color: var(--ink-400);
  font-size: 12.5px;
}

.password-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.password-form .alert {
  margin-top: 2px;
}

.show-toggle {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--ink-500);
  font-size: 13px;
  cursor: pointer;
  user-select: none;
}

.show-toggle input {
  width: 15px;
  height: 15px;
  accent-color: var(--brand-600);
}

.form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 4px;
}

@media (max-width: 860px) {
  .profile-grid {
    grid-template-columns: 1fr;
  }
}
</style>
