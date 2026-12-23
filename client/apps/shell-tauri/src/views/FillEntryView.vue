<template>
  <div class="fill-page">
    <header class="fill-top">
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
          <strong>老年痴呆症<br class="brand-break" />量表输入系统</strong>
          <span>量表填写</span>
        </div>
      </div>
      <router-link :to="auth.isLoggedIn ? '/subjects' : '/login'" class="staff-link">
        {{ auth.isLoggedIn ? '返回工作台' : '工作人员登录' }}
      </router-link>
    </header>

    <main class="fill-main" :class="{ 'is-form': step === 'form' }">
      <!-- 步骤 1：输入邀请码 -->
      <section v-if="step === 'code'" class="fill-card">
        <p class="eyebrow">受邀填写</p>
        <h1>请输入邀请码</h1>
        <p class="card-lead">请向医生或研究人员获取邀请码，输入后开始填写量表。</p>

        <div v-if="inactivityNotice" class="alert alert-info big-alert" role="status">
          {{ inactivityNotice }}
        </div>

        <form class="code-form" @submit.prevent="submitCode">
          <label class="field">
            <span class="field-label">邀请码</span>
            <input
              v-model.trim="code"
              class="input code-input"
              type="text"
              autocomplete="off"
              autocapitalize="characters"
              spellcheck="false"
              maxlength="32"
              placeholder="请输入邀请码"
            />
          </label>
          <p v-if="codeError" class="alert alert-danger big-alert" role="alert">{{ codeError }}</p>
          <button type="submit" class="btn btn-primary btn-lg code-submit" :disabled="validating">
            {{ validating ? '验证中…' : '下一步' }}
          </button>
        </form>

        <p class="privacy-note">数据仅用于临床研究，本页不会显示证件号、诊断等敏感信息。</p>
      </section>

      <!-- 步骤 2：选择授权量表 -->
      <section v-else-if="step === 'scale' && invite" class="fill-card">
        <p class="eyebrow">选择量表</p>
        <h1>您好，{{ invite.subjectName }}</h1>
        <p class="card-lead">
          {{ FILLER_TYPE_LABELS[invite.fillerType] ?? '受邀者' }}填写 · 编号 {{ invite.subjectNoMasked }}
          <template v-if="invite.expiresAt"> · 有效期至 {{ formatDateTime(invite.expiresAt) }}</template>
        </p>

        <div v-if="submittedNotice" class="alert alert-info big-alert" role="status">
          {{ submittedNotice }}
        </div>

        <div v-if="supplementCount" class="alert alert-info big-alert" role="status">
          评估者已打回 {{ supplementCount }} 份量表需要补填：请打开对应量表，在原作答基础上补全缺失项后重新提交，已填写内容会保留。
        </div>

        <div v-if="enterError || hardFailIssues.length" class="alert alert-danger big-alert" role="alert">
          <p v-if="enterError" class="hard-fail-title">{{ enterError }}</p>
          <p
            v-for="issue in hardFailIssues"
            :key="`${issue.code}-${issue.path}`"
            class="hard-fail-line"
          >
            [{{ issue.code }}] {{ issue.path }}：{{ issue.message }}
          </p>
        </div>

        <ul class="scale-options">
          <li v-for="scaleCode in sortedAllowedSections" :key="scaleCode">
            <button
              type="button"
              class="scale-option"
              :class="{
                'is-submitted': isSubmittedScale(scaleCode),
                'is-unavailable': isUnavailableScale(scaleCode),
                'is-supplement': isSupplementScale(scaleCode)
              }"
              :disabled="entering || isSubmittedScale(scaleCode) || isUnavailableScale(scaleCode)"
              @click="chooseScale(scaleCode)"
            >
              <span class="scale-option-main">
                <span class="scale-option-name">
                  {{ scaleInfo(scaleCode)?.scaleName || scaleCode }}
                </span>
                <span class="scale-option-meta">
                  <span class="scale-option-code">{{ scaleCode }}</span>
                  <span class="scale-option-filler">
                    {{ scaleFillerText(scaleCode) }}
                  </span>
                </span>
              </span>
              <span class="scale-option-arrow">
                {{
                  isSubmittedScale(scaleCode)
                    ? '已提交'
                    : isUnavailableScale(scaleCode)
                      ? '其他邀请码填写中'
                      : entering
                        ? '正在进入…'
                        : isSupplementScale(scaleCode)
                          ? '待补填 →'
                          : '开始填写 →'
                }}
              </span>
            </button>
          </li>
        </ul>

        <button type="button" class="btn btn-ghost btn-lg" :disabled="entering" @click="backToCode">
          返回重新输入邀请码
        </button>
      </section>

      <!-- 步骤 3：填写量表 -->
      <template v-else-if="step === 'form' && active">
        <FillForm
          :key="fillKey"
          :invite-code="code.trim()"
          :subject-name="active.subjectName"
          :subject-no-masked="active.subjectNoMasked"
          :filler-type="active.fillerType"
          :supplement-required="active.supplementRequired"
          :scale-code="active.scaleCode"
          :assessment-id="active.assessmentId"
          :initial-version="active.assessmentVersion"
          :responses="active.responses"
          :definition="active.definition"
          @submitted="onSubmitted"
          @inactivity="onInactivity"
          @exit="onExit"
          @invite-invalid="onInviteInvalid"
          @reload="onReload"
        />
      </template>

      <!-- 邀请码失效 -->
      <section v-else-if="step === 'invalid'" class="fill-card center-card" role="alert">
        <p class="eyebrow">邀请码无效</p>
        <h1>该链接已失效，请联系医生重新获取</h1>
        <p class="card-lead">邀请码可能已过期、已作废或已经提交，请向医生或研究人员索取新的邀请码。</p>
        <button type="button" class="btn btn-primary btn-lg" @click="backToCode">
          重新输入邀请码
        </button>
      </section>

      <!-- 提交完成 -->
      <section v-else-if="step === 'done'" class="fill-card center-card" role="status">
        <div class="done-mark" aria-hidden="true">
          <svg viewBox="0 0 24 24">
            <path d="M5 12.5l4.5 4.5L19 7.5" />
          </svg>
        </div>
        <h1>全部量表已提交，等待评估者确认</h1>
        <p class="card-lead">
          您的作答已提交给医生，待评估者核对确认后完成评分。无需再次操作，可以关闭本页面。
        </p>
        <button type="button" class="btn btn-secondary btn-lg" @click="backToCode">返回</button>
      </section>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { validateScaleDefinition, type ScaleDefinition, type ValidationIssue } from '@r4/renderer'
import FillForm from '../components/FillForm.vue'
import { isInviteInvalid } from '../services/api'
import { fillApi, inviteApi } from '../services/endpoints'
import type { FillEnterResult, InviteValidateResult, ItemResponse } from '../services/types'
import { useAuthStore } from '../stores/auth'
import {
  describeError,
  FILLER_ROLE_LABELS,
  FILLER_TYPE_LABELS,
  formatDateTime
} from '../utils/format'

type Step = 'code' | 'scale' | 'form' | 'invalid' | 'done'

type ActiveFill = {
  subjectName: string
  subjectNoMasked: string
  fillerType: number
  supplementRequired: boolean
  scaleCode: string
  definition: ScaleDefinition
  assessmentId: string
  assessmentVersion: number
  responses: ItemResponse[]
}

const auth = useAuthStore()

const step = ref<Step>('code')
const code = ref('')
const invite = ref<InviteValidateResult | null>(null)
const active = ref<ActiveFill | null>(null)
const fillKey = ref(0)
const validating = ref(false)
const entering = ref(false)
const codeError = ref('')
const enterError = ref('')
const submittedNotice = ref('')
const inactivityNotice = ref('')
const hardFailIssues = ref<ValidationIssue[]>([])

const isSubmittedScale = (scaleCode: string): boolean =>
  (invite.value?.submittedSections ?? []).includes(scaleCode)

const isSupplementScale = (scaleCode: string): boolean =>
  (invite.value?.supplementSections ?? []).includes(scaleCode)

const isUnavailableScale = (scaleCode: string): boolean =>
  (invite.value?.unavailableSections ?? []).includes(scaleCode)

const supplementCount = computed(
  () => (invite.value?.supplementSections ?? []).filter((s) => !isSubmittedScale(s)).length
)

const scaleInfo = (scaleCode: string) =>
  (invite.value?.allowedScales ?? []).find((item) => item.scaleCode === scaleCode)

const scaleFillerText = (scaleCode: string): string => {
  const filler = scaleInfo(scaleCode)?.filler ?? invite.value?.fillerType ?? 1
  return FILLER_ROLE_LABELS[filler] ?? ''
}

const sortedAllowedSections = computed(() => {
  const sections = invite.value?.allowedSections ?? []
  const fillerOf = (scaleCode: string): number => {
    const filler = scaleInfo(scaleCode)?.filler ?? invite.value?.fillerType ?? 1
    return filler >= 1 && filler <= 4 ? filler : 3
  }
  return sections
    .map((scaleCode, index) => ({ scaleCode, index, filler: fillerOf(scaleCode) }))
    .sort((a, b) => a.filler - b.filler || a.index - b.index)
    .map((entry) => entry.scaleCode)
})

const submitCode = async () => {
  codeError.value = ''
  inactivityNotice.value = ''
  submittedNotice.value = ''
  const value = code.value.trim()
  if (!value) {
    codeError.value = '请输入邀请码。'
    return
  }
  if (validating.value) return
  validating.value = true
  try {
    const result = await inviteApi.validate(value)
    if (!result.allowedSections || result.allowedSections.length === 0) {
      codeError.value = '该邀请码未授权任何量表，请联系医生重新获取。'
      return
    }
    invite.value = result
    step.value = 'scale'
  } catch (err) {
    if (isInviteInvalid(err)) {
      step.value = 'invalid'
    } else {
      codeError.value = describeError(err, '验证邀请码失败，请稍后重试')
    }
  } finally {
    validating.value = false
  }
}

const parseEnter = (scaleCode: string, result: FillEnterResult): ActiveFill | null => {
  let raw: unknown
  try {
    raw = JSON.parse(result.scaleDefinition)
  } catch {
    enterError.value = '量表内容校验未通过，已阻止渲染'
    hardFailIssues.value = [
      { code: 'META_LOAD_FAILED', path: 'scaleDefinition', message: '量表定义不是合法 JSON' }
    ]
    return null
  }
  const validation = validateScaleDefinition(raw)
  const issues: ValidationIssue[] = [...validation.issues]
  if (validation.definition && validation.definition.scaleCode !== scaleCode) {
    issues.push({
      code: 'META_SCALE_MISMATCH',
      path: '$.scaleCode',
      message: `量表定义 ${validation.definition.scaleCode} 与所选量表 ${scaleCode} 不一致`
    })
  }
  if (!validation.definition || issues.length > 0) {
    enterError.value = '量表内容校验未通过，已阻止渲染，请联系医生重新获取。'
    hardFailIssues.value = issues
    return null
  }
  return {
    subjectName: result.subjectName,
    subjectNoMasked: invite.value?.subjectNoMasked ?? '',
    fillerType: result.fillerType ?? invite.value?.fillerType ?? 1,
    supplementRequired: result.supplementRequired ?? isSupplementScale(scaleCode),
    scaleCode,
    definition: validation.definition,
    assessmentId: result.assessmentId,
    assessmentVersion: result.assessmentVersion,
    responses: result.responses ?? []
  }
}

const chooseScale = async (scaleCode: string) => {
  enterError.value = ''
  hardFailIssues.value = []
  if (entering.value) return
  entering.value = true
  try {
    const result = await fillApi.enter(code.value.trim(), scaleCode)
    const parsed = parseEnter(scaleCode, result)
    if (!parsed) return
    active.value = parsed
    fillKey.value += 1
    step.value = 'form'
  } catch (err) {
    if (isInviteInvalid(err)) step.value = 'invalid'
    else enterError.value = describeError(err, '进入填写失败，请稍后重试')
  } finally {
    entering.value = false
  }
}

const onReload = async () => {
  const current = active.value
  if (!current || entering.value) return
  enterError.value = ''
  hardFailIssues.value = []
  entering.value = true
  try {
    const result = await fillApi.enter(code.value.trim(), current.scaleCode)
    const parsed = parseEnter(current.scaleCode, result)
    if (!parsed) {
      active.value = null
      step.value = 'scale'
      return
    }
    active.value = parsed
    fillKey.value += 1
  } catch (err) {
    if (isInviteInvalid(err)) step.value = 'invalid'
    else enterError.value = describeError(err, '重新加载失败，请稍后重试')
  } finally {
    entering.value = false
  }
}

const onSubmitted = () => {
  const current = active.value
  if (!current || !invite.value) {
    step.value = 'done'
    return
  }
  const submitted = new Set(invite.value.submittedSections ?? [])
  submitted.add(current.scaleCode)
  const supplement = (invite.value.supplementSections ?? []).filter(
    (section) => section !== current.scaleCode
  )
  invite.value = {
    ...invite.value,
    submittedSections: [...submitted],
    supplementSections: supplement
  }
  const remaining = invite.value.allowedSections.filter((section) => !submitted.has(section))
  active.value = null
  if (remaining.length > 0) {
    submittedNotice.value = `《${current.definition.name || current.scaleCode}》已提交，还有 ${remaining.length} 份量表待填写，请继续填写。`
    step.value = 'scale'
  } else {
    submittedNotice.value = ''
    step.value = 'done'
  }
}

const onInviteInvalid = () => {
  active.value = null
  invite.value = null
  step.value = 'invalid'
}

const onInactivity = () => {
  active.value = null
  invite.value = null
  code.value = ''
  submittedNotice.value = ''
  inactivityNotice.value = '长时间未操作，填写内容已自动保存。请重新输入邀请码继续填写。'
  step.value = 'code'
}

const onExit = async () => {
  active.value = null
  enterError.value = ''
  hardFailIssues.value = []
  inactivityNotice.value = ''
  if (!invite.value || !code.value.trim()) {
    backToCode()
    return
  }
  submittedNotice.value = '填写内容已保存，可继续选择量表填写。'
  step.value = 'scale'
  try {
    invite.value = await inviteApi.validate(code.value.trim())
  } catch (err) {
    if (isInviteInvalid(err)) step.value = 'invalid'
  }
}

const backToCode = () => {
  code.value = ''
  invite.value = null
  active.value = null
  codeError.value = ''
  enterError.value = ''
  submittedNotice.value = ''
  hardFailIssues.value = []
  step.value = 'code'
}
</script>

<style scoped>
.fill-page {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  font-size: 20px;
  background:
    radial-gradient(circle at 85% -10%, rgba(124, 201, 191, 0.22), transparent 42%),
    radial-gradient(circle at 0% 100%, rgba(124, 201, 191, 0.14), transparent 46%),
    var(--canvas);
}

.fill-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 20px clamp(18px, 4vw, 48px);
}

.brand {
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
  background: var(--brand-800);
  color: #b9ece4;
}

.brand-mark svg {
  width: 24px;
  height: 24px;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.brand-text strong {
  font-size: 17px;
  letter-spacing: 0.03em;
  color: var(--ink-900);
}

.brand-text span {
  font-size: 13px;
  letter-spacing: 0.12em;
  color: var(--ink-400);
}

.brand-break {
  display: none;
}

.staff-link {
  padding: 8px 16px;
  border: 1px solid var(--line-strong);
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.72);
  color: var(--ink-700);
  font-size: 16px;
  font-weight: 600;
  white-space: nowrap;
}

.staff-link:hover {
  border-color: var(--brand-300);
  color: var(--brand-800);
  background: #fff;
}

.fill-main {
  flex: 1;
  width: min(920px, 100%);
  margin: 0 auto;
  padding: 12px clamp(16px, 4vw, 32px) 72px;
}

.fill-main:not(.is-form) {
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.fill-card {
  width: min(560px, 100%);
  margin: 0 auto;
  padding: clamp(26px, 4vw, 40px);
  background: var(--paper);
  border: 1px solid #e3e9e6;
  border-radius: 18px;
  box-shadow: var(--shadow-md);
}

.fill-card h1 {
  margin-top: 10px;
  font-family: var(--font-serif);
  font-size: clamp(26px, 3.4vw, 34px);
  line-height: 1.35;
  color: var(--ink-900);
}

.card-lead {
  margin-top: 12px;
  color: var(--ink-500);
  font-size: 20px;
  line-height: 1.7;
}

.center-card {
  text-align: center;
}

.center-card .card-lead {
  margin-bottom: 24px;
}

.big-alert {
  margin-top: 18px;
  font-size: 19px;
}

.hard-fail-title {
  font-weight: 700;
}

.hard-fail-line {
  margin-top: 4px;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 14px;
}

.code-form {
  margin-top: 10px;
}

.field {
  gap: 8px;
}

.field-label {
  font-size: 17px;
}

.code-input {
  height: 60px;
  padding: 0 18px;
  border-radius: 12px;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 28px;
  font-weight: 700;
  letter-spacing: 0.12em;
  text-transform: uppercase;
  text-align: center;
}

.code-submit {
  width: 100%;
  height: 56px;
  margin-top: 20px;
  font-size: 21px;
}

.privacy-note {
  margin-top: 22px;
  padding-top: 16px;
  border-top: 1px solid var(--line);
  color: var(--ink-400);
  font-size: 15px;
  line-height: 1.7;
  text-align: center;
}

.scale-options {
  list-style: none;
  margin: 22px 0 12px;
  padding: 0;
  display: grid;
  gap: 12px;
}

.scale-option {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 76px;
  padding: 14px 22px;
  border: 1px solid var(--line-strong);
  border-radius: 14px;
  background: #fbfcfb;
  color: var(--ink-900);
  font-size: 22px;
  font-weight: 600;
  text-align: left;
  transition: border-color 0.15s ease, background-color 0.15s ease, box-shadow 0.15s ease;
}

.scale-option:hover:not(:disabled) {
  border-color: var(--brand-500);
  background: var(--brand-50);
  box-shadow: 0 0 0 3px rgba(20, 149, 138, 0.12);
}

.scale-option:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.scale-option.is-submitted,
.scale-option.is-unavailable {
  background: #f3f6f5;
}

.scale-option.is-submitted .scale-option-arrow {
  color: var(--success);
}

.scale-option.is-unavailable .scale-option-arrow {
  color: var(--ink-400);
}

.scale-option.is-supplement {
  border-color: var(--amber);
  background: #fffaf0;
}

.scale-option.is-supplement .scale-option-arrow {
  color: var(--amber);
}

.scale-option-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.scale-option-name {
  font-family: var(--font-serif);
  font-size: 22px;
  font-weight: 700;
  color: var(--ink-900);
}

.scale-option-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 15px;
  font-weight: 500;
}

.scale-option-code {
  font-family: ui-monospace, Consolas, monospace;
  letter-spacing: 0.04em;
  color: var(--ink-500);
}

.scale-option-filler {
  padding: 1px 8px;
  border-radius: 99px;
  background: #eef6f4;
  color: var(--brand-800);
  font-size: 14px;
}

.scale-option-arrow {
  color: var(--brand-700);
  font-size: 19px;
  white-space: nowrap;
}

.done-mark {
  display: grid;
  place-items: center;
  width: 74px;
  height: 74px;
  margin: 0 auto 18px;
  border-radius: 50%;
  background: #eef9f5;
  border: 1px solid #bfe3d8;
  color: var(--success);
}

.done-mark svg {
  width: 38px;
  height: 38px;
  fill: none;
  stroke: currentColor;
  stroke-width: 2.4;
  stroke-linecap: round;
  stroke-linejoin: round;
}

@media (max-width: 640px) {
  .fill-top {
    padding: 14px 16px;
  }
  .brand-break {
    display: inline;
  }
  .brand-text span {
    display: none;
  }
}
</style>
