<template>
  <div class="subjects-page">
    <header class="page-head">
      <div>
        <p class="eyebrow">受试者主档</p>
        <h2>受试者列表</h2>
        <p class="head-sub">按姓名、拼音或受试者编号检索；列表不展示证件号与手机号</p>
      </div>
      <div class="head-actions">
        <button type="button" class="btn btn-primary" @click="openCreate">新建受试者</button>
      </div>
    </header>

    <section class="panel">
      <div class="toolbar">
        <div class="search-box">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <circle cx="11" cy="11" r="6.5" />
            <path d="M16 16l4.5 4.5" />
          </svg>
          <input
            v-model="keyword"
            type="search"
            class="search-input"
            placeholder="搜索姓名 / 拼音 / 编号"
            aria-label="搜索受试者"
          />
        </div>
        <span class="result-count">共 {{ total }} 位受试者</span>
      </div>

      <div v-if="error" class="alert alert-danger" role="alert">{{ error }}</div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>受试者编号</th>
              <th>姓名</th>
              <th>性别</th>
              <th>年龄</th>
              <th>教育程度</th>
              <th>诊断代码</th>
              <th>状态</th>
              <th>入组日期</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody v-if="!loading && subjects.length">
            <tr v-for="subject in subjects" :key="subject.id">
              <td class="mono">{{ subject.subjectNo }}</td>
              <td>
                <router-link :to="`/subjects/${subject.id}`" class="link">
                  {{ subject.name }}
                </router-link>
              </td>
              <td>{{ GENDER_LABELS[subject.gender] ?? '—' }}</td>
              <td>{{ ageText(subject) }}</td>
              <td>{{ subject.eduLevel ? EDU_LABELS[subject.eduLevel] ?? '—' : '—' }}</td>
              <td>{{ subject.diagnosisCode ?? '—' }}</td>
              <td>
                <span class="badge badge-idle">
                  {{ subject.subjectStatus ? SUBJECT_STATUS_LABELS[subject.subjectStatus] ?? '—' : '—' }}
                </span>
              </td>
              <td>{{ formatDate(subject.enrollDate) }}</td>
              <td>
                <router-link :to="`/subjects/${subject.id}`" class="link">查看</router-link>
              </td>
            </tr>
          </tbody>
        </table>
        <p v-if="loading" class="empty-state">正在加载受试者…</p>
        <p v-else-if="!hasRows" class="empty-state">
          {{ keyword.trim() ? '没有匹配的受试者，可尝试其他关键字' : '暂无受试者，点击右上角「新建受试者」开始建档' }}
        </p>
      </div>

      <footer v-if="totalPages > 1" class="pager">
        <span>第 {{ page }} / {{ totalPages }} 页</span>
        <div class="pager-actions">
          <button type="button" class="btn btn-secondary btn-sm" :disabled="page <= 1" @click="goPage(page - 1)">
            上一页
          </button>
          <button
            type="button"
            class="btn btn-secondary btn-sm"
            :disabled="page >= totalPages"
            @click="goPage(page + 1)"
          >
            下一页
          </button>
        </div>
      </footer>
    </section>

    <div v-if="showCreate" class="modal-backdrop" @click.self="closeCreate">
      <div class="modal" role="dialog" aria-modal="true" aria-labelledby="create-subject-title">
        <div class="modal-head">
          <div>
            <p class="eyebrow">受试者主档</p>
            <h3 id="create-subject-title" class="modal-title">新建受试者</h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="closeCreate">×</button>
        </div>

        <form class="create-form" @submit.prevent="submitCreate">
          <div class="form-grid">
            <label class="field">
              <span class="field-label">姓名<span class="req">*</span></span>
              <input v-model.trim="form.name" class="input" type="text" placeholder="受试者姓名" />
            </label>
            <label class="field">
              <span class="field-label">姓名拼音</span>
              <input v-model.trim="form.namePy" class="input" type="text" placeholder="选填，用于拼音检索" />
            </label>
            <label class="field">
              <span class="field-label">性别<span class="req">*</span></span>
              <select v-model.number="form.gender" class="select">
                <option :value="1">男</option>
                <option :value="2">女</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">出生日期</span>
              <input v-model="form.birthDate" class="input" type="date" />
            </label>
            <label class="field">
              <span class="field-label">手机号</span>
              <input v-model.trim="form.phone" class="input" type="tel" maxlength="11" placeholder="选填，11 位手机号" />
            </label>
            <label class="field">
              <span class="field-label">证件号</span>
              <input
                v-model.trim="form.idCardNo"
                class="input"
                type="text"
                maxlength="18"
                placeholder="选填，保存时加密存储"
              />
            </label>
            <label class="field">
              <span class="field-label">受教育年限</span>
              <input v-model="form.educationYears" class="input" type="number" min="0" max="30" step="1" placeholder="0–30" />
            </label>
            <label class="field">
              <span class="field-label">教育程度</span>
              <select v-model="form.eduLevel" class="select">
                <option value="">未填写</option>
                <option v-for="(label, code) in EDU_LABELS" :key="code" :value="Number(code)">{{ label }}</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">诊断代码</span>
              <input v-model="form.diagnosisCode" class="input" type="number" min="0" step="1" placeholder="选填" />
            </label>
            <label class="field">
              <span class="field-label">入组状态</span>
              <select v-model.number="form.subjectStatus" class="select">
                <option v-for="(label, code) in SUBJECT_STATUS_LABELS" :key="code" :value="Number(code)">{{ label }}</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">入组日期</span>
              <input v-model="form.enrollDate" class="input" type="date" />
            </label>
            <label class="field span-2">
              <span class="field-label">备注</span>
              <textarea v-model.trim="form.remark" class="textarea" rows="2" placeholder="选填" />
            </label>
          </div>

          <p v-if="formError" class="alert alert-danger form-alert" role="alert">{{ formError }}</p>

          <div class="modal-foot">
            <button type="button" class="btn btn-secondary" :disabled="saving" @click="closeCreate">取消</button>
            <button type="submit" class="btn btn-primary" :disabled="saving">
              {{ saving ? '保存中…' : '保存并建档' }}
            </button>
          </div>
        </form>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { subjectApi } from '../services/endpoints'
import type { Subject, SubjectPayload } from '../services/types'
import {
  calcAge,
  describeError,
  EDU_LABELS,
  formatDate,
  GENDER_LABELS,
  localToday,
  SUBJECT_STATUS_LABELS
} from '../utils/format'

const router = useRouter()

const keyword = ref('')
const subjects = ref<Subject[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)
const error = ref('')
let searchTimer: ReturnType<typeof setTimeout> | undefined
let requestSeq = 0

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize)))
const hasRows = computed(() => subjects.value.length > 0)

const ageText = (subject: Subject): string => {
  const age = calcAge(subject.birthDate)
  return age == null ? '—' : `${age} 岁`
}

const load = async () => {
  const seq = ++requestSeq
  loading.value = true
  error.value = ''
  try {
    const result = await subjectApi.list({ page: page.value, size: pageSize, keyword: keyword.value })
    if (seq !== requestSeq) return
    subjects.value = result.records ?? []
    total.value = result.total ?? subjects.value.length
  } catch (err) {
    if (seq !== requestSeq) return
    error.value = describeError(err, '加载受试者失败')
    subjects.value = []
    total.value = 0
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

const goPage = (next: number) => {
  if (next < 1 || next > totalPages.value) return
  page.value = next
  void load()
}

// P-06：搜索 300ms 防抖
watch(keyword, () => {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    page.value = 1
    void load()
  }, 300)
})

onMounted(() => void load())
onBeforeUnmount(() => {
  if (searchTimer) clearTimeout(searchTimer)
})

// ---------- 新建受试者 ----------
const showCreate = ref(false)
const saving = ref(false)
const formError = ref('')

const emptyForm = () => ({
  name: '',
  namePy: '',
  gender: 1,
  birthDate: '',
  phone: '',
  idCardNo: '',
  educationYears: '' as string | number,
  eduLevel: '' as '' | number,
  diagnosisCode: '' as string | number,
  subjectStatus: 1,
  enrollDate: localToday(),
  remark: ''
})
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

const toOptionalNumber = (value: string | number): number | null => {
  if (value === '' || value === null || value === undefined) return null
  const num = Number(value)
  return Number.isNaN(num) ? null : num
}

const submitCreate = async () => {
  formError.value = ''
  if (!form.name) {
    formError.value = '请填写受试者姓名。'
    return
  }
  if (form.gender !== 1 && form.gender !== 2) {
    formError.value = '请选择性别。'
    return
  }
  if (form.phone && !/^1\d{10}$/.test(form.phone)) {
    formError.value = '手机号应为 11 位数字。'
    return
  }
  if (form.idCardNo && !/^\d{17}[\dXx]$/.test(form.idCardNo)) {
    formError.value = '证件号应为 18 位（末位可为 X）。'
    return
  }
  const educationYears = toOptionalNumber(form.educationYears)
  if (educationYears != null && (educationYears < 0 || educationYears > 30)) {
    formError.value = '受教育年限应在 0–30 之间。'
    return
  }
  const payload: SubjectPayload = {
    name: form.name,
    namePy: form.namePy || null,
    gender: form.gender,
    birthDate: form.birthDate || null,
    phone: form.phone || null,
    idCardNo: form.idCardNo || null,
    educationYears,
    eduLevel: form.eduLevel === '' ? null : Number(form.eduLevel),
    diagnosisCode: toOptionalNumber(form.diagnosisCode),
    subjectStatus: form.subjectStatus,
    enrollDate: form.enrollDate || null,
    remark: form.remark || null
  }
  saving.value = true
  try {
    const created = await subjectApi.create(payload)
    showCreate.value = false
    await router.push(`/subjects/${created.id}`)
  } catch (err) {
    formError.value = describeError(err, '新建受试者失败，请稍后重试')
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
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.search-box {
  position: relative;
  width: min(360px, 100%);
}

.search-box svg {
  position: absolute;
  left: 12px;
  top: 50%;
  width: 17px;
  height: 17px;
  transform: translateY(-50%);
  fill: none;
  stroke: var(--ink-400);
  stroke-width: 1.8;
  stroke-linecap: round;
  pointer-events: none;
}

.search-input {
  width: 100%;
  height: 38px;
  padding: 0 12px 0 36px;
  border: 1px solid var(--line-strong);
  border-radius: 9px;
  background: #fff;
  font-size: 13.5px;
}

.search-input:focus {
  outline: none;
  border-color: var(--brand-500);
  box-shadow: 0 0 0 3px rgba(20, 149, 138, 0.13);
}

.result-count {
  color: var(--ink-400);
  font-size: 12.5px;
}

.table-wrap {
  overflow-x: auto;
}

.mono {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12.5px;
  color: var(--ink-700);
}

.pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
  color: var(--ink-500);
  font-size: 12.5px;
}

.pager-actions {
  display: flex;
  gap: 8px;
}

.btn-sm {
  height: 32px;
  padding: 0 12px;
  font-size: 12.5px;
}

.create-form .form-alert {
  margin-top: 14px;
}
</style>
