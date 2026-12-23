<template>
  <article ref="rootRef" class="bnt-paper" :class="{ 'is-readonly': props.readonly }">
    <header class="bnt-head">
      <div>
        <p class="eyebrow">评估者判定 · {{ props.definition.scaleCode }}</p>
        <h3 class="bnt-title">{{ props.definition.name }}</h3>
        <p class="bnt-guide">
          核对受试者逐卡作答与是否点开提示，为每张图卡判定「正确」（自发命名正确）、「提示后正确」或「错误」。
          受试者已填的作答与提示记录不可修改。
        </p>
      </div>
      <div class="bnt-meta">
        <span class="bnt-code">{{ props.definition.scaleCode }}</span>
        <span>v{{ props.definition.version }}</span>
        <span>{{ cards.length }} 张图卡</span>
      </div>
    </header>

    <div class="summary-bar">
      <span class="summary-chip">已判定 <strong>{{ judgedCount }}</strong> / {{ cards.length }} 张</span>
      <span class="summary-chip">点开提示 <strong>{{ hintCount }}</strong> 张</span>
      <span class="summary-chip">其中提示后正确 <strong>{{ cuedCount }}</strong> 张</span>
    </div>

    <div class="table-wrap">
      <table class="judge-table">
        <thead>
          <tr>
            <th class="col-no">#</th>
            <th class="col-card">图卡 · 目标词</th>
            <th class="col-ans">受试者作答</th>
            <th class="col-hint">是否点开提示</th>
            <th class="col-cho">提示后三选一</th>
            <th class="col-judge">判定</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="(card, index) in cards"
            :key="card.no"
            :class="{
              'is-judged': bntJudgment(props.modelValue, card),
              'is-focused': focusedCode === card.namCode
            }"
          >
            <td class="col-no">{{ index + 1 }}</td>
            <td class="col-card">
              <span class="card-no">图卡 {{ card.labelNo }}</span>
              <span class="card-word">{{ card.targetWord }}</span>
            </td>
            <td class="col-ans">
              <span v-if="bntIsNa(props.modelValue, card)" class="ans-na">NA</span>
              <span v-else-if="bntValue(props.modelValue, card.ansCode).trim()" class="ans-text">
                {{ bntValue(props.modelValue, card.ansCode) }}
              </span>
              <span v-else class="muted">未作答</span>
            </td>
            <td class="col-hint">
              <span v-if="bntHintOpened(props.modelValue, card)" class="tag tag-hint">已点开提示</span>
              <span v-else class="tag tag-plain">未点开提示</span>
            </td>
            <td class="col-cho">
              <span v-if="bntValue(props.modelValue, card.choCode)" class="ans-text">
                {{ choText(card) }}
              </span>
              <span v-else class="muted">未选择</span>
            </td>
            <td class="col-judge">
              <div class="judge-btns" role="group" :aria-label="`图卡 ${card.labelNo} 判定`">
                <button
                  type="button"
                  class="judge-btn is-correct"
                  :class="{ 'is-active': bntJudgment(props.modelValue, card) === 'correct' }"
                  :disabled="props.readonly"
                  @click="judge(card, 'correct')"
                >
                  正确
                </button>
                <button
                  type="button"
                  class="judge-btn is-cued"
                  :class="{ 'is-active': bntJudgment(props.modelValue, card) === 'cued' }"
                  :disabled="props.readonly"
                  @click="judge(card, 'cued')"
                >
                  提示后正确
                </button>
                <button
                  type="button"
                  class="judge-btn is-wrong"
                  :class="{ 'is-active': bntJudgment(props.modelValue, card) === 'wrong' }"
                  :disabled="props.readonly"
                  @click="judge(card, 'wrong')"
                >
                  错误
                </button>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </article>
</template>

<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import type { AnswerMap, ScaleDefinition } from '@r4/renderer'
import {
  applyBntJudgment,
  bntCards,
  bntHintOpened,
  bntIsNa,
  bntJudgment,
  bntValue,
  type BntCard,
  type BntJudgment
} from '../utils/bnt'

const props = withDefaults(
  defineProps<{
    definition: ScaleDefinition
    modelValue: AnswerMap
    readonly?: boolean
  }>(),
  { readonly: false }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: AnswerMap): void
}>()

const cards = computed(() => bntCards(props.definition))

const judgedCount = computed(
  () => cards.value.filter((card) => bntJudgment(props.modelValue, card) !== null).length
)

const hintCount = computed(
  () => cards.value.filter((card) => bntHintOpened(props.modelValue, card)).length
)

const cuedCount = computed(
  () => cards.value.filter((card) => bntJudgment(props.modelValue, card) === 'cued').length
)

const choText = (card: BntCard) => {
  const code = bntValue(props.modelValue, card.choCode)
  const option = card.choOptions.find((opt) => opt.code === code)
  return option ? `${option.code} ${option.label}` : code
}

const judge = (card: BntCard, judgment: BntJudgment) => {
  if (props.readonly) return
  emit('update:modelValue', applyBntJudgment(props.modelValue, card, judgment))
}

const rootRef = ref<HTMLElement | null>(null)
const focusedCode = ref('')
let focusTimer: ReturnType<typeof setTimeout> | undefined

const focusCard = async (namCode: string) => {
  const card = cards.value.find((entry) => entry.namCode === namCode)
  if (!card) return
  await nextTick()
  const rows = rootRef.value?.querySelectorAll<HTMLElement>('.judge-table tbody tr')
  const row = rows?.[cards.value.indexOf(card)]
  if (!row) return
  row.scrollIntoView({ behavior: 'smooth', block: 'center' })
  focusedCode.value = namCode
  if (focusTimer) clearTimeout(focusTimer)
  focusTimer = setTimeout(() => {
    if (focusedCode.value === namCode) focusedCode.value = ''
  }, 2600)
}

defineExpose({ focusCard })
</script>

<style scoped>
.bnt-paper {
  max-width: 1000px;
  padding: clamp(20px, 3vw, 36px);
  background: var(--paper);
  border: 1px solid #e3e9e6;
  border-radius: 14px;
  box-shadow:
    0 24px 56px -32px rgba(9, 45, 43, 0.35),
    0 2px 8px rgba(9, 45, 43, 0.05);
}

.bnt-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding-bottom: 14px;
  margin-bottom: 14px;
  border-bottom: 2px solid var(--brand-900);
}

.bnt-title {
  margin-top: 6px;
  font-family: var(--font-serif);
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--ink-900);
}

.bnt-guide {
  margin-top: 5px;
  color: var(--ink-500);
  font-size: 13px;
  line-height: 1.7;
}

.bnt-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  padding-bottom: 3px;
  color: var(--ink-400);
  font-size: 12px;
  white-space: nowrap;
}

.bnt-code {
  padding: 3px 8px;
  border: 1px solid var(--line);
  border-radius: 5px;
  background: #f7f9f8;
  color: var(--ink-700);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11px;
}

.summary-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.summary-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 28px;
  padding: 0 12px;
  border: 1px solid var(--brand-100);
  border-radius: 99px;
  background: var(--brand-50);
  color: var(--brand-800);
  font-size: 12.5px;
  font-weight: 600;
}

.summary-chip strong {
  font-variant-numeric: tabular-nums;
}

.table-wrap {
  overflow-x: auto;
  border: 1px solid var(--line);
  border-radius: 10px;
}

.judge-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13.5px;
}

.judge-table th {
  padding: 10px 10px;
  border-bottom: 1px solid var(--line-strong);
  background: #f7f9f8;
  color: var(--ink-700);
  font-size: 12.5px;
  font-weight: 700;
  text-align: left;
  white-space: nowrap;
}

.judge-table td {
  padding: 9px 10px;
  border-bottom: 1px solid #edf1ef;
  vertical-align: middle;
}

.judge-table tbody tr:last-child td {
  border-bottom: none;
}

.judge-table tbody tr.is-judged td {
  background: #fbfdfc;
}

.judge-table tbody tr.is-focused td {
  animation: bnt-focus-flash 2.6s ease-out;
}

@keyframes bnt-focus-flash {
  0%,
  55% {
    background: #fff3cf;
  }
  100% {
    background: transparent;
  }
}

.col-no {
  width: 40px;
  color: var(--ink-400);
  font-variant-numeric: tabular-nums;
}

.col-card {
  white-space: nowrap;
}

.card-no {
  color: var(--ink-500);
  font-size: 12px;
  margin-right: 6px;
}

.card-word {
  font-family: var(--font-serif);
  font-size: 16px;
  font-weight: 700;
  color: var(--ink-900);
}

.ans-text {
  color: var(--ink-900);
  font-weight: 600;
}

.ans-na {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 9px;
  border: 1px solid var(--line);
  border-radius: 99px;
  background: #f4f6f5;
  color: var(--ink-500);
  font-size: 12px;
  font-weight: 700;
}

.muted {
  color: var(--ink-400);
}

.tag {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 10px;
  border-radius: 99px;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.tag-hint {
  border: 1px solid #f0d9a8;
  background: #fbf7ee;
  color: #8a5a12;
}

.tag-plain {
  border: 1px solid var(--line);
  background: #f4f6f5;
  color: var(--ink-500);
}

.judge-btns {
  display: flex;
  gap: 6px;
}

.judge-btn {
  height: 32px;
  padding: 0 12px;
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  background: #fff;
  color: var(--ink-700);
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
}

.judge-btn:hover:not(:disabled) {
  border-color: var(--brand-500);
}

.judge-btn.is-correct.is-active {
  border-color: var(--success);
  background: #eef9f5;
  color: #0b5f4f;
  box-shadow: 0 0 0 2px rgba(14, 124, 102, 0.16);
}

.judge-btn.is-cued.is-active {
  border-color: #d99b33;
  background: #fbf7ee;
  color: #7a4e0c;
  box-shadow: 0 0 0 2px rgba(217, 155, 51, 0.18);
}

.judge-btn.is-wrong.is-active {
  border-color: var(--danger);
  background: var(--danger-bg);
  color: #8f1d14;
  box-shadow: 0 0 0 2px rgba(180, 35, 24, 0.14);
}

@media (max-width: 720px) {
  .bnt-head {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }
}
</style>
