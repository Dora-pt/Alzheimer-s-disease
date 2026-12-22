<template>
  <div class="sites-page">
    <header class="page-head">
      <div>
        <p class="eyebrow">多中心管理</p>
        <h2>医院中心</h2>
        <p class="head-sub">各医院共用同一系统，数据按中心编码隔离；医生注册时选择所属中心</p>
      </div>
      <div class="head-actions">
        <button type="button" class="btn btn-primary" @click="openCreate">新建中心</button>
      </div>
    </header>

    <section class="panel">
      <div class="toolbar">
        <span class="result-count">共 {{ sites.length }} 个中心{{ activeCount ? ` · ${activeCount} 个启用中` : '' }}</span>
        <button type="button" class="btn btn-secondary btn-sm" :disabled="loading" @click="load">
          {{ loading ? '刷新中…' : '刷新' }}
        </button>
      </div>

      <p v-if="error" class="alert alert-danger toolbar-alert" role="alert">{{ error }}</p>
      <p v-if="notice" class="alert alert-success toolbar-alert" role="status">{{ notice }}</p>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>中心编码</th>
              <th>中心名称</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody v-if="sites.length">
            <tr v-for="site in sites" :key="site.id">
              <td class="mono">{{ site.siteCode }}</td>
              <td>
                {{ site.siteName }}
                <span v-if="site.siteCode === auth.siteCode" class="chip chip-muted self-tag">当前中心</span>
              </td>
              <td>
                <span class="badge" :class="site.status === 1 ? 'badge-done' : 'badge-idle'">
                  {{ site.status === 1 ? '启用中' : '已停用' }}
                </span>
              </td>
              <td>
                <button
                  type="button"
                  class="btn btn-secondary btn-sm"
                  :disabled="busyId === site.id || (site.status === 1 && site.siteCode === auth.siteCode)"
                  :title="site.status === 1 && site.siteCode === auth.siteCode ? '不能停用当前账号所属中心' : ''"
                  @click="toggleStatus(site)"
                >
                  {{ busyId === site.id ? '处理中…' : site.status === 1 ? '停用' : '启用' }}
                </button>
              </td>
            </tr>
          </tbody>
        </table>
        <p v-if="loading && !sites.length" class="empty-state">正在加载中心列表…</p>
        <p v-else-if="!loading && !sites.length" class="empty-state">暂无中心，点击右上角「新建中心」添加</p>
      </div>
    </section>

    <div v-if="showCreate" class="modal-backdrop" @click.self="closeCreate">
      <div class="modal narrow" role="dialog" aria-modal="true" aria-labelledby="create-site-title">
        <div class="modal-head">
          <div>
            <p class="eyebrow">医院中心</p>
            <h3 id="create-site-title" class="modal-title">新建中心</h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="closeCreate">×</button>
        </div>

        <form class="create-form" @submit.prevent="submitCreate">
          <div class="form-stack">
            <label class="field">
              <span class="field-label">中心编码<span class="req">*</span></span>
              <input
                v-model.trim="form.siteCode"
                class="input"
                type="text"
                maxlength="16"
                autocomplete="off"
                placeholder="2-16 位字母、数字、下划线或连字符，如 HOSP01"
              />
            </label>
            <label class="field">
              <span class="field-label">中心名称<span class="req">*</span></span>
              <input
                v-model.trim="form.siteName"
                class="input"
                type="text"
                maxlength="128"
                placeholder="医院或研究中心全称"
              />
            </label>
          </div>

          <p v-if="formError" class="alert alert-danger form-alert" role="alert">{{ formError }}</p>

          <div class="modal-foot">
            <button type="button" class="btn btn-secondary" :disabled="saving" @click="closeCreate">
              取消
            </button>
            <button type="submit" class="btn btn-primary" :disabled="saving">
              {{ saving ? '保存中…' : '保存' }}
            </button>
          </div>
        </form>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { siteApi } from '../services/endpoints'
import type { Site } from '../services/types'
import { useAuthStore } from '../stores/auth'
import { describeError } from '../utils/format'

const SITE_CODE_RE = /^[A-Za-z0-9_-]{2,16}$/

const auth = useAuthStore()

const sites = ref<Site[]>([])
const loading = ref(false)
const error = ref('')
const notice = ref('')
const busyId = ref<string | null>(null)

const activeCount = computed(() => sites.value.filter((site) => site.status === 1).length)

const load = async () => {
  loading.value = true
  error.value = ''
  try {
    sites.value = await siteApi.list()
  } catch (err) {
    error.value = describeError(err, '加载中心列表失败')
  } finally {
    loading.value = false
  }
}

onMounted(() => void load())

const toggleStatus = async (site: Site) => {
  if (busyId.value) return
  busyId.value = site.id
  error.value = ''
  notice.value = ''
  const nextStatus = site.status === 1 ? 0 : 1
  try {
    const updated = await siteApi.updateStatus(site.id, nextStatus)
    const index = sites.value.findIndex((item) => item.id === site.id)
    if (index >= 0) sites.value[index] = updated
    notice.value = `已${nextStatus === 1 ? '启用' : '停用'}中心「${updated.siteName}」`
  } catch (err) {
    error.value = describeError(err, '更新中心状态失败')
  } finally {
    busyId.value = null
  }
}

const showCreate = ref(false)
const saving = ref(false)
const formError = ref('')

const emptyForm = () => ({ siteCode: '', siteName: '' })
const form = reactive(emptyForm())

const openCreate = () => {
  Object.assign(form, emptyForm())
  formError.value = ''
  showCreate.value = true
}

const closeCreate = () => {
  if (saving.value) return
  showCreate.value = false
}

const submitCreate = async () => {
  formError.value = ''
  if (!SITE_CODE_RE.test(form.siteCode)) {
    formError.value = '中心编码须为 2-16 位字母、数字、下划线或连字符。'
    return
  }
  if (!form.siteName) {
    formError.value = '请填写中心名称。'
    return
  }
  if (saving.value) return
  saving.value = true
  try {
    const created = await siteApi.create({ siteCode: form.siteCode, siteName: form.siteName })
    showCreate.value = false
    notice.value = `已新建中心「${created.siteName}」`
    error.value = ''
    await load()
  } catch (err) {
    formError.value = describeError(err, '新建中心失败，请稍后重试')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.result-count {
  color: var(--ink-400);
  font-size: 12.5px;
}

.toolbar-alert {
  margin-bottom: 12px;
}

.table-wrap {
  overflow-x: auto;
}

.mono {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12.5px;
  color: var(--ink-700);
}

.self-tag {
  margin-left: 8px;
}

.btn-sm {
  height: 32px;
  padding: 0 12px;
  font-size: 12.5px;
}

.form-stack {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.create-form .form-alert {
  margin-top: 14px;
}
</style>
