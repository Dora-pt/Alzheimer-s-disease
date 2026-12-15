<template>
  <div class="assessment-page">
    <div class="crumb-row">
      <nav class="breadcrumb" aria-label="面包屑">
        <router-link to="/subjects" class="crumb-link">受试者</router-link>
        <span class="crumb-sep">›</span>
        <router-link v-if="subject" :to="`/subjects/${subject.id}`" class="crumb-link">
          {{ subject.name }}
        </router-link>
        <span v-else class="crumb-muted">受试者详情</span>
        <span class="crumb-sep">›</span>
        <router-link v-if="subject && visit" :to="`/subjects/${subject.id}`" class="crumb-link">
          第 {{ (visit.visitNo ?? 0) + 1 }} 次访视 · {{ VISIT_TYPE_LABELS[visit.visitType] ?? '访视' }}
        </router-link>
        <span v-else class="crumb-muted">访视</span>
        <span class="crumb-sep">›</span>
        <span class="crumb-current" aria-current="page">{{ scaleTitle }}</span>
      </nav>
      <router-link v-if="subject" :to="`/subjects/${subject.id}`" class="back-link">
        ← 返回受试者详情
      </router-link>
    </div>

    <div v-if="pageError" class="alert alert-danger" role="alert">{{ pageError }}</div>
    <p v-else-if="loading" class="empty-state">正在加载量表…</p>

    <div v-else-if="hardFailIssues.length" class="alert alert-danger hard-fail" role="alert">
      <p class="hard-fail-title">量表元数据校验未通过，已阻止渲染（不降级显示）</p>
      <p
        v-for="issue in hardFailIssues"
        :key="`${issue.code}-${issue.path}`"
        class="hard-fail-line"
      >
        [{{ issue.code }}] {{ issue.path }}：{{ issue.message }}
      </p>
    </div>

    <template v-else-if="assessment && definition && subject && visit">
      <div v-if="reloadError" class="alert alert-danger" role="alert">{{ reloadError }}</div>
      <AssessmentEditor
        :key="editorKey"
        :assessment-id="assessment.id"
        :scale-code="assessment.scaleCode || definition.scaleCode"
        :scale-version="assessment.scaleVersion"
        :definition="definition"
        :responses="responses"
        :initial-version="assessment.version"
        :subject-name="subject.name"
        :visit-label="`第 ${(visit.visitNo ?? 0) + 1} 次访视 · ${VISIT_TYPE_LABELS[visit.visitType] ?? '访视'}`"
        :readonly="isReadonly"
        :readonly-reason="readonlyReason"
        @reload="reloadLatest"
      />
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { validateScaleDefinition, type ScaleDefinition, type ValidationIssue } from '@r4/renderer'
import AssessmentEditor from '../components/AssessmentEditor.vue'
import { assessmentApi, scaleApi, subjectApi, visitApi } from '../services/endpoints'
import type { Assessment, ItemResponse, Subject, Visit } from '../services/types'
import { describeError, VISIT_TYPE_LABELS } from '../utils/format'

const route = useRoute()

const loading = ref(true)
const pageError = ref('')
const reloadError = ref('')
const hardFailIssues = ref<ValidationIssue[]>([])
const assessment = ref<Assessment | null>(null)
const visit = ref<Visit | null>(null)
const subject = ref<Subject | null>(null)
const definition = ref<ScaleDefinition | null>(null)
const responses = ref<ItemResponse[]>([])
const editorKey = ref(0)

const scaleTitle = computed(
  () => assessment.value?.scaleName || definition.value?.name || assessment.value?.scaleCode || '量表'
)

const isReadonly = computed(() => {
  const a = assessment.value
  const v = visit.value
  if (!a || !v) return false
  return (a.status ?? 0) >= 2 || v.status === 3
})

const readonlyReason = computed(() => {
  const a = assessment.value
  const v = visit.value
  if (!a || !v) return ''
  if (v.status === 3) return '访视已锁定'
  if (a.status === 3) return '量表已锁定'
  if (a.status === 2) return '量表已完成'
  return ''
})

const load = async () => {
  loading.value = true
  pageError.value = ''
  reloadError.value = ''
  hardFailIssues.value = []
  try {
    const id = String(route.params.id)
    const data = await assessmentApi.get(id)
    const [visitData, subjectData] = await Promise.all([
      visitApi.get(data.visitId),
      subjectApi.get(data.subjectId)
    ])
    assessment.value = data
    visit.value = visitData
    subject.value = subjectData

    if (!data.scaleCode) {
      throw new Error('量表记录缺少 scaleCode，无法加载量表定义')
    }
    const [detail, responseList] = await Promise.all([
      scaleApi.get(data.scaleCode, data.scaleVersion || undefined),
      assessmentApi.responses(id)
    ])
    const result = validateScaleDefinition(detail.definition)
    const issues: ValidationIssue[] = [...result.issues]
    if (result.definition && result.definition.scaleCode !== data.scaleCode) {
      issues.push({
        code: 'META_SCALE_MISMATCH',
        path: '$.scaleCode',
        message: `量表定义 ${result.definition.scaleCode} 与评估记录 ${data.scaleCode} 不一致`
      })
    }
    if (issues.length > 0 || !result.definition) {
      hardFailIssues.value = issues
      definition.value = null
      return
    }
    definition.value = result.definition
    responses.value = responseList
    editorKey.value += 1
  } catch (err) {
    pageError.value = describeError(err, '加载量表失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

const reloadLatest = async () => {
  const current = assessment.value
  if (!current) return
  reloadError.value = ''
  try {
    const [latest, latestResponses, latestVisit] = await Promise.all([
      assessmentApi.get(current.id),
      assessmentApi.responses(current.id),
      visitApi.get(current.visitId)
    ])
    assessment.value = latest
    responses.value = latestResponses
    visit.value = latestVisit
    editorKey.value += 1
  } catch (err) {
    reloadError.value = describeError(err, '重新加载失败，请稍后重试')
  }
}

onMounted(() => void load())
watch(
  () => route.params.id,
  () => {
    if (route.name === 'AssessmentForm') void load()
  }
)
</script>

<style scoped>
.assessment-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.crumb-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.breadcrumb {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
  font-size: 13px;
}

.crumb-link {
  color: var(--brand-700);
  font-weight: 600;
}

.crumb-link:hover {
  text-decoration: underline;
}

.crumb-sep {
  color: var(--line-strong);
}

.crumb-muted {
  color: var(--ink-400);
}

.crumb-current {
  color: var(--ink-700);
  font-weight: 600;
}

.back-link {
  color: var(--ink-500);
  font-size: 12.5px;
  white-space: nowrap;
}

.back-link:hover {
  color: var(--brand-700);
}

.hard-fail {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.hard-fail-title {
  font-weight: 700;
}

.hard-fail-line {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12px;
}
</style>
