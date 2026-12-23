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
      <section v-if="scoreResult" class="panel score-panel" :class="`is-${scoreResult.tone}`" role="status">
        <div class="score-head">
          <p class="eyebrow">量表计分</p>
          <p class="score-headline">{{ scoreResult.headline }}</p>
          <p class="score-desc">{{ scoreResult.desc }}</p>
        </div>
        <div
          v-if="scoreResult.lines.length || scoreResult.missing.length || scoreResult.norms.length"
          class="score-body"
        >
          <ul v-if="scoreResult.lines.length" class="score-lines">
            <li v-for="line in scoreResult.lines" :key="line">{{ line }}</li>
          </ul>
          <div v-if="scoreResult.missing.length" class="score-row">
            <span class="score-row-label">缺项未计分：</span>
            <code v-for="code in scoreResult.missing" :key="code" class="missing-code">{{ code }}</code>
          </div>
          <div v-if="scoreResult.norms.length" class="score-row">
            <span class="score-row-label">界值参考（系统不自动判定）：</span>
            <span v-for="n in scoreResult.norms" :key="n" class="norm-chip">{{ n }}</span>
          </div>
        </div>
      </section>
      <AssessmentEditor
        :key="editorKey"
        :assessment-id="assessment.id"
        :scale-code="assessment.scaleCode || definition.scaleCode"
        :scale-version="assessment.scaleVersion"
        :definition="definition"
        :responses="responses"
        :initial-version="assessment.version"
        :subject-name="subject.name"
        :subject-no="subject.subjectNo"
        :visit-label="`第 ${(visit.visitNo ?? 0) + 1} 次访视 · ${VISIT_TYPE_LABELS[visit.visitType] ?? '访视'}`"
        :filled-by-role="assessment.filledByRole ?? undefined"
        :rater-name="assessment.raterName ?? undefined"
        :readonly="isReadonly"
        :readonly-reason="readonlyReason"
        :answers-locked="answersLocked"
        :can-return-supplement="canReturnSupplement"
        :can-reopen="canReopen"
        :reopen-invite-based="reopenInviteBased"
        @reload="reloadLatest"
        @submitted="reloadLatest"
        @returned="reloadLatest"
        @reopened="reloadLatest"
      />
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  validateScaleDefinition,
  type NormDefinition,
  type ScaleDefinition,
  type ValidationIssue
} from '@r4/renderer'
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
  if (v.status === 3) return true
  if ((a.status ?? 0) >= 2) return true
  if (!a.inviteCodeId) return false
  if ((a.status ?? 0) === 0) return true
  return a.status === 1 && !!a.supplementRequired
})

const readonlyReason = computed(() => {
  const a = assessment.value
  const v = visit.value
  if (!a || !v) return ''
  if (v.status === 3) return '访视已锁定'
  if (a.status === 3) return '量表已锁定'
  if (a.status === 2) return '量表已完成'
  if (a.inviteCodeId && a.status === 1 && a.supplementRequired) {
    return '已打回补填，等待受邀者补填后重新提交；评估者不能改写'
  }
  if (a.inviteCodeId && (a.status ?? 0) === 0) {
    return a.supplementRequired
      ? '已打回补填，等待受邀者补填后重新提交；评估者不能改写'
      : '受邀者填写中，尚待提交；评估者不能改写'
  }
  return ''
})

const pendingInviteConfirm = computed(
  () =>
    assessment.value?.status === 1 &&
    !!assessment.value?.inviteCodeId &&
    !assessment.value?.supplementRequired
)

const answersLocked = computed(() => pendingInviteConfirm.value)

const canReturnSupplement = computed(
  () => pendingInviteConfirm.value && visit.value?.status !== 3
)

const canReopen = computed(
  () =>
    assessment.value?.status === 2 &&
    !assessment.value?.inviteCodeId &&
    visit.value?.status !== 3
)

const reopenInviteBased = computed(() => !!assessment.value?.inviteCodeId)

type ScoreBanner = {
  tone: 'ok' | 'warn' | 'info'
  headline: string
  desc: string
  lines: string[]
  missing: string[]
  norms: string[]
}

const ENGINE_LABELS: Record<string, string> = {
  'v1.8-sum': '自动求和',
  'v1.8-reverse': '反向计分求和',
  'v1.8-formula': '公式计算',
  'v1.8-derived': '合成派生计分',
  'v1.8-rule': '评定者分级规则',
  'v1.8-none': '不计分'
}

const parseCalcDetail = (raw?: string | null): Record<string, unknown> | null => {
  if (!raw) return null
  try {
    const parsed: unknown = JSON.parse(raw)
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, unknown>) : null
  } catch {
    return null
  }
}

const normText = (n: NormDefinition): string =>
  n.type === 'education' ? `${n.education}：界值 ${n.threshold} 分` : `${n.from}–${n.to} 分：${n.label}`

const scoreResult = computed<ScoreBanner | null>(() => {
  const a = assessment.value
  if (!a || (a.status ?? 0) < 2) return null
  const detail = parseCalcDetail(a.calcDetail)
  const engine = typeof detail?.engine === 'string' ? detail.engine : ''
  const engineLabel = ENGINE_LABELS[engine] ?? (engine || '计分引擎')
  const steps = Array.isArray(detail?.steps) ? detail.steps.map(String) : []
  const norms = (definition.value?.scoring?.norms ?? []).map(normText)
  if (a.calcStatus === 1) {
    const output = detail?.output as
      | { total?: number | string; global?: number | string; sb?: number | string }
      | undefined
    if (engine === 'v1.8-rule') {
      const global = output?.global ?? a.totalScore ?? output?.total
      return {
        tone: 'ok',
        headline: `总体分级 ${global ?? '—'}`,
        desc: `CDR 总体分级与 CDR-SB 已自动派生（${engineLabel}）：CDR-SB = ${output?.sb ?? '—'}。界值仅作参考，系统不作自动判定。`,
        lines: steps,
        missing: [],
        norms
      }
    }
    const total = a.totalScore ?? output?.total
    return {
      tone: 'ok',
      headline: `总分 ${total ?? '—'}`,
      desc: `自动计分完成（${engineLabel}）。界值仅作参考，系统不作自动判定。`,
      lines: steps,
      missing: [],
      norms
    }
  }
  if (a.calcStatus === 3) {
    const msg = typeof detail?.message === 'string' ? detail.message : '计分引擎异常'
    return {
      tone: 'warn',
      headline: '计分失败',
      desc: `提交已保存，但自动计分未成功：${msg}。请联系管理员核查量表定义。`,
      lines: [],
      missing: [],
      norms: []
    }
  }
  const missing = Array.isArray(detail?.missing) ? detail.missing.map(String) : []
  if (missing.length > 0) {
    return {
      tone: 'info',
      headline: '未计分（存在缺项）',
      desc: `${engineLabel}：共 ${missing.length} 项未作答，系统不按 0 分补齐，本次不自动计分。`,
      lines: [],
      missing,
      norms: []
    }
  }
  if (engine === 'v1.8-rule') {
    return {
      tone: 'info',
      headline: '评定者分级规则（历史记录未派生）',
      desc: '该记录的计分结果保存于旧版规则，未包含 CDR 自动派生数据；重新提交评分即可由系统自动派生总体分级与 CDR-SB。',
      lines: [],
      missing: [],
      norms: []
    }
  }
  const note = typeof detail?.note === 'string' ? detail.note : ''
  return {
    tone: 'info',
    headline: '本量表不自动计分',
    desc: note && !/v1\.8/.test(note) ? note : '该量表属记录或非自动计分类，作答已完整保存，界面不显示得分。',
    lines: [],
    missing: [],
    norms: []
  }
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

.score-panel {
  display: grid;
  grid-template-columns: minmax(200px, 280px) 1fr;
  gap: 16px 24px;
  padding: 16px 20px;
  border-left: 4px solid var(--brand-500);
}

.score-panel.is-warn {
  border-left-color: var(--danger);
}

.score-panel.is-info {
  border-left-color: var(--ink-400);
}

.score-headline {
  margin-top: 4px;
  font-family: var(--font-serif);
  font-size: 26px;
  font-weight: 700;
  color: var(--ink-900);
  font-variant-numeric: tabular-nums;
}

.score-desc {
  margin-top: 6px;
  color: var(--ink-500);
  font-size: 12.5px;
  line-height: 1.7;
}

.score-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
  align-self: center;
}

.score-lines {
  margin: 0;
  padding-left: 18px;
  display: grid;
  gap: 3px;
  color: var(--ink-700);
  font-size: 12.5px;
  line-height: 1.6;
}

.score-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--ink-500);
}

.score-row-label {
  font-weight: 600;
  color: var(--ink-700);
}

.missing-code {
  padding: 1px 6px;
  border-radius: 5px;
  background: #fdf1ee;
  color: var(--danger);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11.5px;
}

.norm-chip {
  padding: 1px 8px;
  border-radius: 99px;
  background: #eef6f4;
  color: var(--brand-800);
  font-size: 12px;
}

@media (max-width: 720px) {
  .score-panel {
    grid-template-columns: 1fr;
  }
}
</style>
