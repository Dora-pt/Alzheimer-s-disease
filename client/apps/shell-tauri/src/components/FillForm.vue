<template>
  <div class="fill-form">
    <header class="fill-head">
      <div>
        <p class="eyebrow">量表填写 · {{ props.scaleCode }}</p>
        <h1>{{ props.definition.name }}</h1>
        <p class="fill-sub">{{ fillSubtitle }}</p>
      </div>
      <div class="fill-status" :class="`is-${statusTone}`" role="status" aria-live="polite">
        <span class="status-dot" />
        <span>{{ statusLabel }}</span>
      </div>
    </header>

    <div v-if="props.supplementRequired" class="alert alert-info banner" role="status">
      <strong>打回补填：已填内容已保留</strong>
      <span>评估者已将该量表打回补填，请在原作答基础上补全缺失项后重新提交。</span>
    </div>

    <div v-if="!online || saveState === 'offline'" class="alert alert-amber banner" role="status">
      <strong>连接中断，已本地暂存草稿</strong>
      <span v-if="draftSupported">填写内容已加密暂存在本机，恢复网络后会自动上传。</span>
      <span v-else>请保持本页面打开，网络恢复后会自动继续保存。</span>
    </div>

    <div v-if="saveState === 'conflict'" class="alert alert-danger banner conflict" role="alert">
      <div>
        <strong>填写内容已在其他端更新</strong>
        <span>请重新加载最新内容后继续填写，重新加载会丢弃本机尚未上传的改动。</span>
      </div>
      <button type="button" class="btn btn-secondary btn-lg" @click="emit('reload')">重新加载</button>
    </div>

    <div v-if="restoreNotice" class="alert alert-info banner" role="status">{{ restoreNotice }}</div>
    <div v-if="hiddenNotice" class="alert alert-info banner" role="status">{{ hiddenNotice }}</div>

    <div v-if="submitMessage" class="alert alert-danger banner" role="alert">{{ submitMessage }}</div>

    <BntFill
      v-if="isBnt"
      class="fill-paper"
      :definition="props.definition"
      :model-value="answers"
      :readonly="isReadonly"
      :invite-code="props.inviteCode"
      @update:model-value="onAnswersUpdate"
    />
    <ScalePaperForm
      v-else
      ref="paperRef"
      class="fill-paper"
      :definition="props.definition"
      :model-value="answers"
      :is-item-visible="isVisible"
      font-size="large"
      kicker="请按实际情况填写"
      :subtitle="fillSubtitle"
      :readonly="isReadonly"
      @update:model-value="onAnswersUpdate"
    />

    <footer v-if="!isReadonly" class="fill-foot panel">
      <div class="foot-progress">
        <span>已完成</span>
        <strong>{{ displayProgress.answeredTotal }} / {{ displayProgress.requiredTotal }} {{ progressUnit }}</strong>
        <div
          class="progress-track"
          role="progressbar"
          :aria-valuenow="displayProgress.pct"
          aria-valuemin="0"
          aria-valuemax="100"
        >
          <i class="progress-fill" :style="{ width: `${displayProgress.pct}%` }" />
        </div>
      </div>
      <div class="foot-actions">
        <button
          type="button"
          class="btn btn-secondary btn-lg exit-btn"
          :disabled="submitting || exiting"
          @click="onExit"
        >
          {{ exiting ? '保存中…' : '保存并退出' }}
        </button>
        <button
          type="button"
          class="btn btn-primary btn-lg submit-btn"
          :disabled="submitting || saveState === 'conflict'"
          @click="onRequestSubmit"
        >
          {{ submitting ? '提交中…' : '提交' }}
        </button>
      </div>
    </footer>

    <div
      v-if="validationOpen && validationIssues.length"
      class="modal-backdrop"
      @click.self="validationOpen = false"
    >
      <div
        class="modal narrow validation-modal"
        role="alertdialog"
        aria-modal="true"
        aria-labelledby="fill-validation-title"
      >
        <div class="modal-head">
          <div>
            <p class="eyebrow">提交前检查</p>
            <h3 id="fill-validation-title" class="modal-title">
              {{
                isBnt
                  ? `还有 ${validationIssues.length} 张图卡尚未测试`
                  : `还有 ${validationIssues.length} 项未填写`
              }}
            </h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="validationOpen = false">×</button>
        </div>
        <p v-if="isBnt" class="validation-tip">
          请继续完成全部图卡测试后再提交，系统不会自动将未测试的图卡记为 NA。
        </p>
        <ul class="validation-list">
          <li v-for="issue in visibleIssues" :key="issue.itemCode">
            {{ issue.message }}
          </li>
        </ul>
        <p v-if="hiddenIssueCount > 0" class="validation-more">
          另有 {{ hiddenIssueCount }} 项未列出。
        </p>
        <div class="modal-foot">
          <button type="button" class="btn btn-primary btn-lg" @click="validationOpen = false">
            {{ isBnt ? '继续测试' : '返回检查' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="confirmingSubmit" class="modal-backdrop" @click.self="closeConfirm">
      <div class="modal narrow confirm-modal" role="dialog" aria-modal="true" aria-labelledby="fill-submit-title">
        <div class="modal-head">
          <div>
            <p class="eyebrow">提交确认</p>
            <h3 id="fill-submit-title" class="modal-title">确认提交？</h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="closeConfirm">×</button>
        </div>
        <p class="confirm-text">
          提交后不能再次修改，作答将交给评估者核对确认；如填写有误请联系医生。
        </p>
        <div class="modal-foot">
          <button type="button" class="btn btn-secondary btn-lg" :disabled="submitting" @click="closeConfirm">
            返回检查
          </button>
          <button type="button" class="btn btn-primary btn-lg" :disabled="submitting" @click="confirmSubmit">
            {{ submitting ? '提交中…' : '确认提交' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { AnswerIssue, AnswerMap, ScaleDefinition } from '@r4/renderer'
import BntFill from './BntFill.vue'
import ScalePaperForm from './ScalePaperForm.vue'
import { useAssessmentSession } from '../composables/useAssessmentSession'
import { useScaleForm } from '../composables/useScaleForm'
import { isInviteInvalid } from '../services/api'
import { fillApi } from '../services/endpoints'
import type { ItemResponse, SaveResponsesResult } from '../services/types'
import { bntMissingIssues, bntProgress, isBntScale } from '../utils/bnt'
import { FILLER_TYPE_LABELS } from '../utils/format'

const props = defineProps<{
  inviteCode: string
  subjectName: string
  subjectNoMasked?: string
  fillerType?: number
  supplementRequired?: boolean
  scaleCode: string
  assessmentId: string
  initialVersion: number
  responses: ItemResponse[]
  definition: ScaleDefinition
}>()

const fillSubtitle = computed(() => {
  const parts = [props.subjectName]
  if (props.subjectNoMasked) parts.push(`编号 ${props.subjectNoMasked}`)
  parts.push(`${FILLER_TYPE_LABELS[props.fillerType ?? 1] ?? '受邀者'}填写`)
  return parts.join(' · ')
})

const emit = defineEmits<{
  (e: 'submitted'): void
  (e: 'inactivity'): void
  (e: 'exit'): void
  (e: 'invite-invalid'): void
  (e: 'reload'): void
}>()

// P-07：30 分钟无操作自动暂存并回到输入邀请码步骤
const IDLE_MS = 30 * 60 * 1000

const {
  answers,
  setDefinition,
  hydrate,
  replaceAnswers,
  isVisible,
  progress,
  hiddenNotice,
  validate,
  payload
} = useScaleForm()

setDefinition(props.definition)
hydrate(props.responses)

const initialSavedCodes = props.responses
  .filter((item) => !item.isNa && item.value != null && item.value !== '' && item.value !== 'null')
  .map((item) => item.itemCode)

const notifyInviteIfInvalid = (error: unknown) => {
  if (isInviteInvalid(error)) emit('invite-invalid')
}

const {
  readonly: lockedAfterSave,
  saveState,
  submitting,
  online,
  draftSupported,
  statusText,
  noteChange,
  saveNow,
  submitNow,
  start
} = useAssessmentSession({
  assessmentId: props.assessmentId,
  scaleCode: props.scaleCode,
  scaleVersion: String(props.definition.version),
  draftKey: `fill-${props.assessmentId}`,
  initialVersion: props.initialVersion,
  initialSavedCodes,
  collectAnswers: () => answers.value,
  replaceAnswers,
  collectPayload: (previouslySaved) => payload(previouslySaved),
  saveRemote: async (
    assessmentId: string,
    assessmentVersion: number,
    responsesPayload: Parameters<typeof fillApi.saveResponses>[3]
  ): Promise<SaveResponsesResult> => {
    try {
      return await fillApi.saveResponses(
        props.inviteCode,
        assessmentId,
        assessmentVersion,
        responsesPayload
      )
    } catch (error) {
      notifyInviteIfInvalid(error)
      throw error
    }
  },
  submitRemote: async (assessmentId: string, assessmentVersion: number) => {
    try {
      return await fillApi.submit(props.inviteCode, assessmentId, assessmentVersion)
    } catch (error) {
      notifyInviteIfInvalid(error)
      throw error
    }
  }
})

const isReadonly = computed(() => lockedAfterSave.value)
const isBnt = computed(() => isBntScale(props.scaleCode))
const displayProgress = computed(() =>
  isBnt.value ? bntProgress(props.definition, answers.value) : progress.value
)
const progressUnit = computed(() => (isBnt.value ? '张图卡' : '项必填'))
const validationIssues = ref<AnswerIssue[]>([])
const validationOpen = ref(false)
const VALIDATION_LIMIT = 8
const visibleIssues = computed(() =>
  isBnt.value ? validationIssues.value : validationIssues.value.slice(0, VALIDATION_LIMIT)
)
const hiddenIssueCount = computed(() =>
  isBnt.value ? 0 : Math.max(0, validationIssues.value.length - VALIDATION_LIMIT)
)
const paperRef = ref<{ expandIncomplete: () => void } | null>(null)
const submitMessage = ref('')
const confirmingSubmit = ref(false)
const restoreNotice = ref('')

const statusTone = computed(() => {
  if (!online.value || saveState.value === 'offline') return 'offline'
  return saveState.value
})

const statusLabel = computed(() => {
  if (statusText.value) return statusText.value
  if (!online.value) return '离线 · 修改将本地暂存'
  return '自动保存已开启'
})

const onAnswersUpdate = (value: AnswerMap) => {
  answers.value = value
}

let ready = false
watch(
  answers,
  () => {
    if (!ready) return
    validationIssues.value = []
    validationOpen.value = false
    submitMessage.value = ''
    noteChange()
  },
  { deep: true }
)

// ---------- 30 分钟无操作超时 ----------
let idleTimer: ReturnType<typeof setTimeout> | undefined
let idleFired = false

const clearIdle = () => {
  if (idleTimer) {
    clearTimeout(idleTimer)
    idleTimer = undefined
  }
}

const onIdle = async () => {
  if (idleFired || isReadonly.value) return
  idleFired = true
  clearIdle()
  await saveNow()
  emit('inactivity')
}

const resetIdle = () => {
  if (idleFired) return
  clearIdle()
  idleTimer = setTimeout(() => void onIdle(), IDLE_MS)
}

const handleActivity = () => resetIdle()

onMounted(async () => {
  window.addEventListener('pointerdown', handleActivity, { passive: true })
  window.addEventListener('keydown', handleActivity)
  resetIdle()
  const restored = await start()
  await nextTick()
  ready = true
  if (restored === 'restored') {
    restoreNotice.value = online.value
      ? '已恢复上次未提交的填写内容，正在自动保存…'
      : '已恢复上次未提交的填写内容，网络恢复后会自动上传。'
  }
})

onBeforeUnmount(() => {
  clearIdle()
  window.removeEventListener('pointerdown', handleActivity)
  window.removeEventListener('keydown', handleActivity)
})

const exiting = ref(false)
const onExit = async () => {
  if (exiting.value || submitting.value) return
  exiting.value = true
  try {
    await saveNow()
    emit('exit')
  } finally {
    exiting.value = false
  }
}

const runSubmitCheck = () => {
  validationIssues.value = isBnt.value
    ? bntMissingIssues(props.definition, answers.value)
    : validate()
  if (validationIssues.value.length > 0) {
    paperRef.value?.expandIncomplete()
    validationOpen.value = true
    return
  }
  confirmingSubmit.value = true
}

const onRequestSubmit = () => {
  submitMessage.value = ''
  runSubmitCheck()
}

const closeConfirm = () => {
  if (submitting.value) return
  confirmingSubmit.value = false
}

const confirmSubmit = async () => {
  const result = await submitNow()
  confirmingSubmit.value = false
  if (result.ok) {
    emit('submitted')
    return
  }
  submitMessage.value = result.message
}
</script>

<style scoped>
.fill-form {
  display: flex;
  flex-direction: column;
  gap: 18px;
  font-size: 20px;
}

.fill-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px 24px;
  flex-wrap: wrap;
}

.fill-head h1 {
  margin-top: 6px;
  font-family: var(--font-serif);
  font-size: clamp(26px, 3.2vw, 34px);
  color: var(--ink-900);
}

.fill-sub {
  margin-top: 4px;
  color: var(--ink-500);
  font-size: 20px;
}

.fill-status {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  padding: 8px 16px;
  border: 1px solid var(--line);
  border-radius: 99px;
  background: var(--paper);
  color: var(--ink-500);
  font-size: 18px;
  font-weight: 600;
  white-space: nowrap;
}

.status-dot {
  flex: none;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--ink-400);
}

.fill-status.is-saving {
  color: var(--amber);
}
.fill-status.is-saving .status-dot {
  background: var(--amber);
  animation: pulse 1s ease-in-out infinite;
}
.fill-status.is-saved {
  color: var(--success);
}
.fill-status.is-saved .status-dot {
  background: var(--success);
}
.fill-status.is-dirty {
  color: var(--amber);
}
.fill-status.is-dirty .status-dot {
  background: var(--amber);
}
.fill-status.is-offline {
  color: var(--amber);
}
.fill-status.is-offline .status-dot {
  background: var(--amber);
}
.fill-status.is-error,
.fill-status.is-conflict {
  color: var(--danger);
}
.fill-status.is-error .status-dot,
.fill-status.is-conflict .status-dot {
  background: var(--danger);
}

@keyframes pulse {
  50% {
    opacity: 0.35;
  }
}

.banner {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 19px;
}

.banner strong {
  font-weight: 700;
}

.banner.conflict {
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.banner.conflict > div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  flex: 1;
}

.validation-tip {
  margin: 0 0 10px;
  color: var(--ink-600);
  font-size: 17px;
  line-height: 1.6;
}

.validation-list {
  margin: 0;
  padding-left: 22px;
  display: grid;
  gap: 6px;
  font-size: 18px;
  line-height: 1.6;
  color: var(--ink-700);
}

.validation-more {
  margin-top: 8px;
  font-size: 16px;
  color: var(--ink-500);
}

/* 填写模式字号 >= 20px */
.fill-paper.paper.text-large {
  --paper-font: 21px;
}

.fill-foot {
  position: sticky;
  bottom: 16px;
  z-index: 20;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px 24px;
  flex-wrap: wrap;
  padding: 16px 22px;
  background: rgba(255, 255, 255, 0.95);
  backdrop-filter: blur(8px);
  box-shadow: var(--shadow-md);
}

.foot-progress {
  flex: 1;
  min-width: 220px;
  display: grid;
  grid-template-columns: auto auto;
  justify-content: start;
  align-items: baseline;
  gap: 4px 12px;
  color: var(--ink-500);
  font-size: 18px;
}

.foot-progress strong {
  color: var(--brand-800);
  font-variant-numeric: tabular-nums;
}

.progress-track {
  grid-column: 1 / -1;
  width: min(320px, 100%);
  height: 8px;
  margin-top: 4px;
  border-radius: 99px;
  background: #e8edeb;
  overflow: hidden;
}

.progress-fill {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, var(--brand-600), var(--brand-500));
  transition: width 0.25s ease;
}

.foot-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.exit-btn {
  height: 52px;
  font-size: 20px;
}

.submit-btn {
  min-width: 160px;
  height: 52px;
  font-size: 20px;
}

.confirm-text {
  color: var(--ink-500);
  font-size: 20px;
  line-height: 1.7;
}
</style>
