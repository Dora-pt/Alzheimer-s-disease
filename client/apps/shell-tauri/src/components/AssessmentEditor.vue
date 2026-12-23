<template>
  <div class="editor">
    <div v-if="props.readonly" class="alert alert-info banner" role="status">
      <strong>{{ props.readonlyReason || '量表已完成或已锁定' }}</strong>
      <span>当前为只读状态，不能修改或提交。</span>
    </div>
    <div v-else-if="submitted" class="alert alert-success banner" role="status">
      <strong>量表已提交</strong>
      <span>提交后量表已锁定，不可再修改。</span>
    </div>
    <div v-else-if="fillerLocked" class="alert alert-info banner" role="status">
      <strong>受试者/知情者填写量表</strong>
      <span>
        作答由填写者本人完成，已锁定不可编辑；评估者核对后点击「提交量表」确认评分，系统将锁定并自动计分。若作答不完整，可点击「打回补填」让原填写者保留已填内容补全后重新提交。
      </span>
    </div>
    <div v-else-if="isBnt && props.answersLocked" class="alert alert-info banner" role="status">
      <strong>受试者图卡作答已锁定，请逐卡判定</strong>
      <span>
        受试者逐卡填写的作答名称与是否点开提示已锁定，不可改写；请核对后为每张图卡判定「正确 / 提示后正确 / 错误」并保存草稿，确认无误后点击「提交量表」，系统将锁定并自动计分。
      </span>
    </div>
    <div v-else-if="props.answersLocked" class="alert alert-info banner" role="status">
      <strong>受邀者已填写的条目已锁定</strong>
      <span>
        灰色不可改的条目为受试者/知情者本人填写，评估者不能改写；其余条目可继续录入或修改评分并保存草稿，确认无误后点击「提交量表」，系统将锁定并自动计分。
      </span>
    </div>

    <div v-if="!online || saveState === 'offline'" class="alert alert-amber banner" role="status">
      <strong>连接中断，已本地暂存草稿</strong>
      <span v-if="draftSupported">作答已通过 Windows 加密暂存本地，恢复网络后会自动补传。</span>
      <span v-else>当前环境不支持本地加密暂存，请不要关闭页面，尽快恢复网络。</span>
    </div>

    <div v-if="saveState === 'conflict'" class="alert alert-danger banner conflict" role="alert">
      <div>
        <strong>保存冲突：该量表已被他人更新（服务端版本 v{{ conflictVersion ?? '未知' }}）</strong>
        <span>你的本地修改已暂存。重新加载将丢弃本地未同步的修改，并使用服务器最新数据。</span>
      </div>
      <button type="button" class="btn btn-secondary btn-sm" @click="emit('reload')">
        重新加载最新数据
      </button>
    </div>

    <div v-if="restoreNotice" class="alert alert-info banner" role="status">{{ restoreNotice }}</div>
    <div v-if="hiddenNotice" class="alert alert-info banner" role="status">{{ hiddenNotice }}</div>

    <header class="page-head">
      <div>
        <p class="eyebrow">量表录入 · {{ props.scaleCode }}</p>
        <h2>{{ props.definition.name }}</h2>
        <div class="chip-row">
          <span class="chip">{{ props.subjectName }}</span>
          <span class="chip">编号 {{ props.subjectNo || '—' }}</span>
          <span class="chip">{{ props.visitLabel }}</span>
          <span class="chip">量表版本 v{{ props.definition.version }}</span>
          <span class="chip chip-muted">{{ filledByLabel }}</span>
          <span class="chip chip-muted">评估负责人 {{ props.raterName || '—' }}</span>
        </div>
      </div>
      <div class="head-actions">
        <span class="font-label">字号</span>
        <FontSizeSwitch v-model="fontSize" />
      </div>
    </header>

    <div
      v-if="submitMessage"
      class="alert banner"
      :class="submitOk ? 'alert-success' : 'alert-danger'"
      role="status"
    >
      {{ submitMessage }}
    </div>

    <div class="action-bar panel">
      <div class="bar-left">
        <div class="save-status" :class="`is-${statusTone}`" role="status" aria-live="polite">
          <span class="status-dot" />
          <span>{{ statusLabel }}</span>
        </div>
        <div class="progress-block">
          <div class="progress-text">
            <span>{{ progressLabel }}</span>
            <strong>{{ displayProgress.answeredTotal }} / {{ displayProgress.requiredTotal }}</strong>
          </div>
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
      </div>
      <div class="bar-right">
        <button
          v-if="props.canReturnSupplement"
          type="button"
          class="btn btn-secondary"
          :disabled="submitting || returning"
          @click="confirmingReturn = true"
        >
          打回补填
        </button>
        <button
          v-if="props.canReopen"
          type="button"
          class="btn btn-secondary"
          :disabled="submitting || reopening"
          @click="confirmingReopen = true"
        >
          打回修改
        </button>
        <button
          v-if="!isReadonly && !fillerLocked"
          type="button"
          class="btn btn-secondary"
          :disabled="!canSaveNow"
          @click="onSaveDraft"
        >
          保存草稿
        </button>
        <button
          v-if="!isReadonly"
          type="button"
          class="btn btn-primary"
          :disabled="submitting || saveState === 'conflict'"
          @click="onRequestSubmit"
        >
          {{ submitting ? '提交中…' : '提交量表' }}
        </button>
      </div>
    </div>

    <BntJudge
      v-if="isBnt"
      ref="bntRef"
      :definition="props.definition"
      :model-value="answers"
      :readonly="isReadonly"
      @update:model-value="onAnswersUpdate"
    />
    <ScalePaperForm
      v-else
      ref="paperRef"
      :definition="props.definition"
      :model-value="answers"
      :is-item-visible="isVisible"
      :font-size="fontSize"
      :readonly="isReadonly"
      :locked-item-codes="lockedItemCodes"
      kicker="量表作答"
      :subtitle="`${props.subjectName}${props.subjectNo ? ` · 编号 ${props.subjectNo}` : ''} · ${props.visitLabel}`"
      @update:model-value="onAnswersUpdate"
    />

    <div
      v-if="validationOpen && validationIssues.length"
      class="modal-backdrop"
      @click.self="validationOpen = false"
    >
      <div
        class="modal narrow validation-modal"
        role="alertdialog"
        aria-modal="true"
        aria-labelledby="editor-validation-title"
      >
        <div class="modal-head">
          <div>
            <p class="eyebrow">提交前检查</p>
            <h3 id="editor-validation-title" class="modal-title">
              {{ isBnt ? '还有图卡未判定' : '还有必填项未填写' }}（{{ validationIssues.length }} 项）
            </h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="validationOpen = false">×</button>
        </div>
        <ul class="validation-list">
          <li v-for="(issue, index) in validationIssues" :key="`${issue.itemCode}-${index}`">
            <button
              type="button"
              class="validation-item"
              :title="`定位到 ${issue.itemCode}`"
              @click="focusIssue(issue.itemCode)"
            >
              <code>{{ issue.itemCode }}</code>
              <span class="validation-msg">{{ issue.message }}</span>
              <span class="validation-jump">定位</span>
            </button>
          </li>
        </ul>
        <div class="modal-foot">
          <button type="button" class="btn btn-primary" @click="validationOpen = false">返回检查</button>
        </div>
      </div>
    </div>

    <div v-if="confirmingSubmit" class="modal-backdrop" @click.self="closeConfirm">
      <div class="modal narrow" role="dialog" aria-modal="true" aria-labelledby="submit-confirm-title">
        <div class="modal-head">
          <div>
            <p class="eyebrow">提交确认</p>
            <h3 id="submit-confirm-title" class="modal-title">确认提交该量表？</h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="closeConfirm">×</button>
        </div>
        <p class="confirm-text">
          提交后量表将锁定并自动计分（该量表支持自动计分时），评估者和受邀者都不能再修改，请确认作答完整。
        </p>
        <dl class="confirm-meta">
          <div>
            <dt>量表</dt>
            <dd>{{ props.definition.name }} · v{{ props.definition.version }}</dd>
          </div>
          <div>
            <dt>受试者</dt>
            <dd>{{ props.subjectName }}{{ props.subjectNo ? `（编号 ${props.subjectNo}）` : '' }}</dd>
          </div>
          <div>
            <dt>访视</dt>
            <dd>{{ props.visitLabel }}</dd>
          </div>
          <div>
            <dt>{{ isBnt ? '已判定图卡' : '必填进度' }}</dt>
            <dd>{{ displayProgress.answeredTotal }} / {{ displayProgress.requiredTotal }} {{ isBnt ? '张' : '项' }}</dd>
          </div>
        </dl>
        <div class="modal-foot">
          <button type="button" class="btn btn-secondary" :disabled="submitting" @click="closeConfirm">
            再检查一下
          </button>
          <button type="button" class="btn btn-primary" :disabled="submitting" @click="confirmSubmit">
            {{ submitting ? '提交中…' : '确认提交' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="confirmingReturn" class="modal-backdrop" @click.self="closeReturn">
      <div class="modal narrow" role="dialog" aria-modal="true" aria-labelledby="return-confirm-title">
        <div class="modal-head">
          <div>
            <p class="eyebrow">打回补填确认</p>
            <h3 id="return-confirm-title" class="modal-title">确认打回给填写者补填？</h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="closeReturn">×</button>
        </div>
        <p class="confirm-text">
          打回后保留已提交的全部作答（不是重填），原邀请码恢复可用并延长有效至至少 24 小时；受邀者用原邀请码进入同一张量表补填缺失项并重新提交后，你再确认评分。
        </p>
        <p v-if="returnError" class="alert alert-danger" role="alert">{{ returnError }}</p>
        <div class="modal-foot">
          <button type="button" class="btn btn-secondary" :disabled="returning" @click="closeReturn">
            取消
          </button>
          <button type="button" class="btn btn-primary" :disabled="returning" @click="confirmReturn">
            {{ returning ? '打回中…' : '确认打回' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="confirmingReopen" class="modal-backdrop" @click.self="closeReopen">
      <div class="modal narrow" role="dialog" aria-modal="true" aria-labelledby="reopen-confirm-title">
        <div class="modal-head">
          <div>
            <p class="eyebrow">打回修改确认</p>
            <h3 id="reopen-confirm-title" class="modal-title">
              {{ props.reopenInviteBased ? '确认打回给填写者修改？' : '确认打回修改该量表？' }}
            </h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="closeReopen">×</button>
        </div>
        <p class="confirm-text">
          {{ reopenConfirmText }}
        </p>
        <p v-if="reopenError" class="alert alert-danger" role="alert">{{ reopenError }}</p>
        <div class="modal-foot">
          <button type="button" class="btn btn-secondary" :disabled="reopening" @click="closeReopen">
            取消
          </button>
          <button type="button" class="btn btn-primary" :disabled="reopening" @click="confirmReopen">
            {{ reopening ? '打回中…' : '确认打回修改' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { collectItems, type AnswerIssue, type AnswerMap, type ScaleDefinition } from '@r4/renderer'
import { FontSizeSwitch } from '@r4/components'
import BntJudge from './BntJudge.vue'
import ScalePaperForm from './ScalePaperForm.vue'
import { useAssessmentSession } from '../composables/useAssessmentSession'
import { useScaleForm } from '../composables/useScaleForm'
import { assessmentApi } from '../services/endpoints'
import type { ItemResponse } from '../services/types'
import { bntJudgeIssues, bntJudgeProgress, isBntScale } from '../utils/bnt'
import { describeError, FILLED_BY_ROLE_LABELS } from '../utils/format'

const props = withDefaults(
  defineProps<{
    assessmentId: string
    scaleCode: string
    scaleVersion: string
    definition: ScaleDefinition
    responses: ItemResponse[]
    initialVersion: number
    subjectName: string
    subjectNo?: string
    visitLabel: string
    filledByRole?: number
    raterName?: string
    readonly?: boolean
    readonlyReason?: string
    answersLocked?: boolean
    canReturnSupplement?: boolean
    canReopen?: boolean
    reopenInviteBased?: boolean
  }>(),
  {
    subjectNo: '',
    filledByRole: undefined,
    raterName: '',
    readonly: false,
    readonlyReason: '',
    answersLocked: false,
    canReturnSupplement: false,
    canReopen: false,
    reopenInviteBased: false
  }
)

const emit = defineEmits<{
  (e: 'reload'): void
  (e: 'submitted'): void
  (e: 'returned'): void
  (e: 'reopened'): void
}>()

const paperRef = ref<{
  expandIncomplete: () => void
  focusItem: (code: string) => void
} | null>(null)
const bntRef = ref<{ focusCard: (code: string) => void } | null>(null)

const isBnt = computed(() => isBntScale(props.scaleCode))

// 受试者/知情者填写的量表作答归填写者，评估者只确认评分、不能编辑任何条目；
// BNT 例外：受试者只填作答/提示记录，评估者仍需逐卡判定 NAM/CUE
const fillerLocked = computed(
  () =>
    props.answersLocked &&
    !isBnt.value &&
    (props.definition.filler === 1 || props.definition.filler === 2)
)

// 评估者施测/混合多人的受邀量表：受邀者（enteredBy 为空）填写的条目锁定，其余可编辑
const lockedItemCodes = computed(() => {
  if (!props.answersLocked) return []
  if (fillerLocked.value) return collectItems(props.definition).map((item) => item.code)
  return props.responses
    .filter((item) => item.enteredBy == null)
    .map((item) => item.itemCode)
})

const filledByLabel = computed(
  () => FILLED_BY_ROLE_LABELS[props.filledByRole ?? 3] ?? '评估者录入'
)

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

const {
  readonly: lockedAfterSave,
  submitted,
  saveState,
  saveError,
  conflictVersion,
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
  scaleVersion: props.scaleVersion,
  draftKey: `assessment-${props.assessmentId}`,
  initialVersion: props.initialVersion,
  initialSavedCodes,
  readonly: props.readonly,
  collectAnswers: () => answers.value,
  replaceAnswers,
  collectPayload: (previouslySaved) => {
    const locked = new Set(lockedItemCodes.value)
    if (locked.size === 0) return payload(previouslySaved)
    const prev = [...previouslySaved].filter((code) => !locked.has(code))
    return payload(prev).filter((entry) => !locked.has(entry.itemCode))
  },
  saveRemote: assessmentApi.saveResponses,
  submitRemote: assessmentApi.submit
})

const isReadonly = computed(() => props.readonly || lockedAfterSave.value)
const displayProgress = computed(() =>
  isBnt.value ? bntJudgeProgress(props.definition, answers.value) : progress.value
)
const progressLabel = computed(() => (isBnt.value ? '已判定图卡' : '必填完成'))
const fontSize = ref<'normal' | 'large'>('normal')
const validationIssues = ref<AnswerIssue[]>([])
const validationOpen = ref(false)
const submitMessage = ref('')
const submitOk = ref(true)
const confirmingSubmit = ref(false)
const restoreNotice = ref('')

const canSaveNow = computed(
  () =>
    !isReadonly.value &&
    !fillerLocked.value &&
    (saveState.value === 'dirty' || saveState.value === 'error')
)

const statusTone = computed(() => {
  if (isReadonly.value) return 'locked'
  if (!online.value || saveState.value === 'offline') return 'offline'
  return saveState.value
})

const statusLabel = computed(() => {
  if (isReadonly.value) return submitted.value ? '已提交' : '只读'
  if (!online.value && saveState.value === 'idle') return '离线 · 改动将本地暂存'
  return statusText.value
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

onMounted(async () => {
  const restored = await start()
  await nextTick()
  ready = true
  if (restored === 'restored') {
    restoreNotice.value = online.value
      ? '已从本地加密草稿恢复未保存的作答，正在同步到服务器…'
      : '已从本地加密草稿恢复未保存的作答，联网后自动补传。'
  } else if (restored === 'stale') {
    restoreNotice.value = '检测到旧版本本地草稿，已丢弃并使用服务器最新数据。'
  }
})

const onSaveDraft = async () => {
  submitMessage.value = ''
  const ok = await saveNow()
  if (!ok && saveState.value === 'error') {
    submitOk.value = false
    submitMessage.value = saveError.value || '保存失败，请稍后重试'
  }
}

const onRequestSubmit = () => {
  submitMessage.value = ''
  validationIssues.value = isBnt.value
    ? bntJudgeIssues(props.definition, answers.value)
    : validate()
  if (validationIssues.value.length > 0) {
    paperRef.value?.expandIncomplete()
    validationOpen.value = true
    return
  }
  confirmingSubmit.value = true
}

const closeConfirm = () => {
  if (submitting.value) return
  confirmingSubmit.value = false
}

const focusIssue = (itemCode: string) => {
  validationOpen.value = false
  nextTick(() => {
    if (isBnt.value) bntRef.value?.focusCard(itemCode)
    else paperRef.value?.focusItem(itemCode)
  })
}

const confirmingReturn = ref(false)
const returning = ref(false)
const returnError = ref('')

const closeReturn = () => {
  if (returning.value) return
  confirmingReturn.value = false
}

const confirmReturn = async () => {
  if (returning.value) return
  returning.value = true
  returnError.value = ''
  try {
    await assessmentApi.returnForSupplement(props.assessmentId, props.initialVersion)
    confirmingReturn.value = false
    emit('returned')
  } catch (err) {
    returnError.value = describeError(err, '打回补填失败，请稍后重试')
  } finally {
    returning.value = false
  }
}

const confirmingReopen = ref(false)
const reopening = ref(false)
const reopenError = ref('')

const reopenConfirmText = computed(() =>
  props.reopenInviteBased
    ? '打回后保留已提交的全部作答（仍为同一份量表，不会新建记录），原邀请码恢复可用并延长有效至至少 24 小时；受邀者用原邀请码进入修改并重新提交后，你再确认评分。'
    : '打回后保留已填写的全部作答（仍为同一份量表，不会新建记录），本次计分结果与统一结果库记录将撤回，量表回到草稿状态；修改完成后重新提交，系统将按最新作答重新计分。'
)

const closeReopen = () => {
  if (reopening.value) return
  confirmingReopen.value = false
}

const confirmReopen = async () => {
  if (reopening.value) return
  reopening.value = true
  reopenError.value = ''
  try {
    await assessmentApi.reopen(props.assessmentId, props.initialVersion)
    confirmingReopen.value = false
    emit('reopened')
  } catch (err) {
    reopenError.value = describeError(err, '打回修改失败，请稍后重试')
  } finally {
    reopening.value = false
  }
}

const confirmSubmit = async () => {
  const result = await submitNow()
  confirmingSubmit.value = false
  submitOk.value = result.ok
  submitMessage.value = result.ok ? '提交成功，量表已锁定。' : result.message
  if (result.ok) {
    validationIssues.value = []
    emit('submitted')
  }
}
</script>

<style scoped>
.editor {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.banner {
  display: flex;
  flex-direction: column;
  gap: 3px;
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
  gap: 3px;
  min-width: 0;
}

.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.font-label {
  color: var(--ink-400);
  font-size: 12px;
}

.page-head {
  margin-bottom: 0;
}

.validation-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: grid;
  gap: 6px;
  max-height: 46vh;
  overflow-y: auto;
  font-size: 15px;
  line-height: 1.6;
  color: var(--ink-700);
}

.validation-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: #fff;
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease;
}

.validation-item:hover,
.validation-item:focus-visible {
  border-color: var(--brand-500);
  background: var(--brand-50);
  outline: none;
}

.validation-item code {
  flex: none;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 13px;
}

.validation-msg {
  flex: 1 1 auto;
  min-width: 0;
}

.validation-jump {
  flex: none;
  padding: 2px 9px;
  border: 1px solid var(--brand-300, #8fc9c1);
  border-radius: 99px;
  background: var(--brand-50, #eef7f5);
  color: var(--brand-800, #0d4f48);
  font-size: 12px;
  font-weight: 600;
}

/* ---------- 固定操作条 ---------- */
.action-bar {
  position: sticky;
  top: 0;
  z-index: 20;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px 24px;
  flex-wrap: wrap;
  padding: 12px 18px;
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(8px);
  box-shadow: var(--shadow-md);
}

.bar-left {
  display: flex;
  align-items: center;
  gap: 22px;
  min-width: 0;
  flex: 1;
}

.bar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.save-status {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 150px;
  color: var(--ink-500);
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
}

.status-dot {
  flex: none;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--ink-400);
}

.save-status.is-saving {
  color: var(--amber);
}
.save-status.is-saving .status-dot {
  background: var(--amber);
  animation: pulse 1s ease-in-out infinite;
}
.save-status.is-saved {
  color: var(--success);
}
.save-status.is-saved .status-dot {
  background: var(--success);
}
.save-status.is-dirty {
  color: var(--amber);
}
.save-status.is-dirty .status-dot {
  background: var(--amber);
}
.save-status.is-offline {
  color: var(--amber);
}
.save-status.is-offline .status-dot {
  background: var(--amber);
}
.save-status.is-error,
.save-status.is-conflict {
  color: var(--danger);
}
.save-status.is-error .status-dot,
.save-status.is-conflict .status-dot {
  background: var(--danger);
}
.save-status.is-locked {
  color: var(--ink-500);
}

@keyframes pulse {
  50% {
    opacity: 0.35;
  }
}

.progress-block {
  flex: 1;
  min-width: 160px;
  max-width: 300px;
}

.progress-text {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 5px;
  color: var(--ink-500);
  font-size: 12px;
}

.progress-text strong {
  color: var(--brand-800);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.progress-track {
  height: 6px;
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

.btn-sm {
  height: 32px;
  padding: 0 12px;
  font-size: 12.5px;
}

/* ---------- 提交确认 ---------- */
.confirm-text {
  color: var(--ink-500);
  font-size: 13px;
  line-height: 1.7;
}

.confirm-meta {
  margin: 16px 0 0;
  display: grid;
  gap: 10px;
  padding: 14px 16px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fafcfb;
}

.confirm-meta > div {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  font-size: 13px;
}

.confirm-meta dt {
  color: var(--ink-500);
}

.confirm-meta dd {
  margin: 0;
  font-weight: 600;
  text-align: right;
}

@media (max-width: 720px) {
  .action-bar {
    top: 0;
    padding: 10px 12px;
    gap: 10px 12px;
  }
  .bar-left {
    flex: 1 1 100%;
    flex-wrap: wrap;
    gap: 8px 14px;
  }
  .bar-right {
    flex: 1 1 100%;
    flex-wrap: wrap;
  }
  .save-status {
    min-width: 0;
  }
  .progress-block {
    min-width: 140px;
  }
}
</style>
