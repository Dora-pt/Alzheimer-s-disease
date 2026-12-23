<template>
  <article class="bnt-paper" :class="{ 'is-readonly': props.readonly }">
    <header class="bnt-head">
      <div>
        <p class="eyebrow">受试者填写 · {{ props.definition.scaleCode }}</p>
        <h3 class="bnt-title">{{ props.definition.name }}</h3>
        <p class="bnt-guide">
          请逐张看图片，在下方填写物品名称；不会时点击「提示」，在 A / B / C 中选择一个。每张图卡限时 30 秒，超时或未填写将记为 NA 并自动进入下一张，不能返回修改。
        </p>
      </div>
      <div class="bnt-meta">
        <span class="bnt-code">{{ props.definition.scaleCode }}</span>
        <span>v{{ props.definition.version }}</span>
        <span>{{ cards.length }} 张图卡</span>
      </div>
    </header>

    <div class="bnt-steps" role="group" aria-label="图卡进度">
      <span
        v-for="(card, index) in cards"
        :key="card.no"
        class="step-chip"
        :class="{
          'is-current': index === currentIndex,
          'is-done': bntCardAnswered(props.modelValue, card)
        }"
        :aria-label="`图卡 ${card.labelNo}`"
        :aria-current="index === currentIndex ? 'step' : undefined"
      >
        {{ index + 1 }}
      </span>
    </div>

    <div v-if="current" class="bnt-stage">
      <div class="stage-view">
        <p class="stage-label">第 {{ currentIndex + 1 }} 张 / 共 {{ cards.length }} 张 · 图卡 {{ current.labelNo }}</p>
        <CardViewer :src="cardSrc ?? undefined" :label="`图卡 ${current.labelNo}`" />
        <Timer20s
          :key="current.no"
          :duration-sec="30"
          :auto-start="!props.readonly"
          :controls="false"
          @done="onTimerDone"
        />
      </div>

      <div class="stage-answer">
        <label class="answer-label" :for="`bnt-ans-${current.no}`">您看到的物品名称</label>
        <input
          :id="`bnt-ans-${current.no}`"
          class="input bnt-input"
          type="text"
          autocomplete="off"
          placeholder="请填写物品名称"
          :value="bntValue(props.modelValue, current.ansCode)"
          :disabled="props.readonly"
          @input="onTextInput"
        />

        <div class="hint-row">
          <button
            type="button"
            class="btn btn-secondary btn-lg hint-btn"
            :class="{ 'is-open': hintOpen }"
            :disabled="props.readonly || hintOpen"
            @click="openHint"
          >
            {{ hintOpen ? '提示已展开' : '提示' }}
          </button>
        </div>

        <div v-if="hintOpen" class="hint-options" role="group" aria-label="三选一">
          <p class="hint-title">请从中选择一个：</p>
          <button
            v-for="option in current.choOptions"
            :key="option.code"
            type="button"
            class="option-btn"
            :class="{ 'is-selected': bntValue(props.modelValue, current.choCode) === option.code }"
            :disabled="props.readonly"
            @click="chooseOption(option.code)"
          >
            <span class="option-code">{{ option.code }}</span>
            <span>{{ option.label }}</span>
          </button>
        </div>

        <div class="stage-nav">
          <button
            type="button"
            class="btn btn-primary btn-lg"
            :disabled="props.readonly || currentIndex >= cards.length - 1"
            @click="onNext"
          >
            {{ currentIndex >= cards.length - 1 ? '已是最后一张' : '下一张' }}
          </button>
        </div>
      </div>
    </div>
  </article>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import type { AnswerMap, ScaleDefinition } from '@r4/renderer'
import { CardViewer, Timer20s } from '@r4/components'
import { fillApi } from '../services/endpoints'
import {
  bntCardAnswered,
  bntCards,
  bntHintOpened,
  bntValue,
  markBntNa,
  type BntCard
} from '../utils/bnt'

const props = withDefaults(
  defineProps<{
    definition: ScaleDefinition
    modelValue: AnswerMap
    readonly?: boolean
    inviteCode?: string
  }>(),
  { readonly: false }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: AnswerMap): void
}>()

const cards = computed(() => bntCards(props.definition))
const initialIndex = () => {
  const list = cards.value
  const pending = list.findIndex((card) => !bntCardAnswered(props.modelValue, card))
  return pending === -1 ? Math.max(0, list.length - 1) : pending
}
const currentIndex = ref(initialIndex())

watch(
  () => cards.value.length,
  (length) => {
    if (currentIndex.value > Math.max(0, length - 1)) currentIndex.value = Math.max(0, length - 1)
  }
)

const current = computed(() => cards.value[currentIndex.value] ?? cards.value[0])
const hintOpen = computed(() =>
  current.value ? bntHintOpened(props.modelValue, current.value) : false
)

const cardSrc = ref<string | null>(null)
let cardObjectUrl: string | null = null
let loadSeq = 0

const releaseCard = () => {
  if (cardObjectUrl) {
    window.URL.revokeObjectURL(cardObjectUrl)
    cardObjectUrl = null
  }
  cardSrc.value = null
}

const loadCard = async (card: BntCard | undefined) => {
  const seq = ++loadSeq
  releaseCard()
  if (!card || !props.inviteCode) return
  try {
    const blob = await fillApi.cardImage(props.inviteCode, card.no)
    if (seq !== loadSeq) return
    cardObjectUrl = window.URL.createObjectURL(blob)
    cardSrc.value = cardObjectUrl
  } catch {
    // 图卡文件缺失或加载失败时保持占位卡
  }
}

watch(
  () => [current.value?.no, props.inviteCode] as const,
  () => void loadCard(current.value),
  { immediate: true }
)

onBeforeUnmount(() => {
  loadSeq += 1
  releaseCard()
})

const advance = () => {
  if (currentIndex.value < cards.value.length - 1) currentIndex.value += 1
}

const leaveCurrentCard = () => {
  const card = current.value
  if (card && !bntCardAnswered(props.modelValue, card)) {
    emit('update:modelValue', markBntNa(props.modelValue, card))
  }
}

const onNext = () => {
  if (props.readonly || currentIndex.value >= cards.value.length - 1) return
  leaveCurrentCard()
  advance()
}

const onTimerDone = (payload: { elapsedSec: number; timedOut: boolean }) => {
  if (!payload.timedOut || props.readonly) return
  leaveCurrentCard()
  advance()
}

const onTextInput = (event: Event) => {
  const card = current.value
  if (!card || props.readonly) return
  const value = (event.target as HTMLInputElement).value
  const next: AnswerMap = { ...props.modelValue }
  if (value.trim() === '') {
    delete next[card.ansCode]
    if (next[card.hintCode] === 'N' && !next[card.choCode]) delete next[card.hintCode]
  } else {
    next[card.ansCode] = value
    if (next[card.hintCode] !== 'Y' && !next[card.choCode]) next[card.hintCode] = 'N'
  }
  emit('update:modelValue', next)
}

const openHint = () => {
  const card = current.value
  if (!card || props.readonly || hintOpen.value) return
  const next: AnswerMap = { ...props.modelValue }
  next[card.hintCode] = 'Y'
  emit('update:modelValue', next)
}

const chooseOption = (optionCode: string) => {
  const card = current.value
  if (!card || props.readonly) return
  const option = card.choOptions.find((o) => o.code === optionCode)
  const next: AnswerMap = { ...props.modelValue }
  next[card.hintCode] = 'Y'
  next[card.choCode] = optionCode
  if (option) next[card.ansCode] = option.label
  emit('update:modelValue', next)
}
</script>

<style scoped>
.bnt-paper {
  max-width: 1000px;
  padding: clamp(24px, 3.6vw, 44px);
  background: var(--paper);
  border: 1px solid #e3e9e6;
  border-radius: 14px;
  box-shadow:
    0 24px 56px -32px rgba(9, 45, 43, 0.35),
    0 2px 8px rgba(9, 45, 43, 0.05);
  font-size: 20px;
}

.bnt-paper.is-readonly .stage-view,
.bnt-paper.is-readonly .stage-answer {
  opacity: 0.85;
}

.bnt-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding-bottom: 16px;
  margin-bottom: 18px;
  border-bottom: 2px solid var(--brand-900);
}

.bnt-title {
  margin-top: 6px;
  font-family: var(--font-serif);
  font-size: 28px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--ink-900);
}

.bnt-guide {
  margin-top: 6px;
  color: var(--ink-500);
  font-size: 19px;
  line-height: 1.7;
}

.bnt-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  padding-bottom: 3px;
  color: var(--ink-400);
  font-size: 14px;
  white-space: nowrap;
}

.bnt-code {
  padding: 3px 8px;
  border: 1px solid var(--line);
  border-radius: 5px;
  background: #f7f9f8;
  color: var(--ink-700);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12px;
}

.bnt-steps {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(42px, 1fr));
  gap: 8px;
  margin-bottom: 20px;
}

.step-chip {
  height: 40px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: #fff;
  color: var(--ink-500);
  font-size: 16px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.step-chip.is-done {
  border-color: var(--brand-300);
  background: var(--brand-50);
  color: var(--brand-800);
}

.step-chip.is-current {
  border-color: var(--brand-600);
  background: var(--brand-600);
  color: #fff;
  box-shadow: 0 0 0 3px rgba(15, 118, 110, 0.16);
}

.bnt-stage {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(280px, 0.85fr);
  gap: 28px;
  align-items: start;
}

.stage-view {
  display: flex;
  flex-direction: column;
  gap: 14px;
  align-items: center;
}

.stage-label {
  align-self: flex-start;
  color: var(--brand-700);
  font-size: 18px;
  font-weight: 700;
}

.stage-answer {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 20px;
  border: 1px solid #e3e9e6;
  border-radius: 12px;
  background: #fafcfb;
}

.answer-label {
  color: var(--ink-700);
  font-size: 20px;
  font-weight: 600;
}

.bnt-input {
  height: 56px;
  font-size: 24px;
  padding: 0 14px;
}

.hint-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.hint-btn {
  min-width: 160px;
  height: 52px;
  font-size: 20px;
}

.hint-btn.is-open {
  border-color: var(--brand-300);
  background: var(--brand-50);
  color: var(--brand-800);
  opacity: 1;
}

.hint-options {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  border: 1px solid var(--brand-100);
  border-radius: 10px;
  background: var(--brand-50);
}

.hint-title {
  color: var(--brand-800);
  font-size: 19px;
  font-weight: 600;
}

.option-btn {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 56px;
  padding: 10px 16px;
  border: 1px solid var(--line-strong);
  border-radius: 10px;
  background: #fff;
  color: var(--ink-900);
  font-size: 22px;
  text-align: left;
}

.option-btn:hover:not(:disabled) {
  border-color: var(--brand-500);
  background: #fff;
}

.option-btn.is-selected {
  border-color: var(--brand-600);
  background: var(--brand-100);
  color: var(--brand-900);
  font-weight: 700;
  box-shadow: 0 0 0 2px rgba(15, 118, 110, 0.18);
}

.option-code {
  flex: none;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: var(--brand-100);
  color: var(--brand-800);
  font-size: 17px;
  font-weight: 700;
}

.option-btn.is-selected .option-code {
  background: var(--brand-600);
  color: #fff;
}

.stage-nav {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-top: 4px;
}

.stage-nav .btn {
  flex: 1;
  height: 52px;
  font-size: 20px;
}

@media (max-width: 860px) {
  .bnt-stage {
    grid-template-columns: 1fr;
  }
  .bnt-head {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }
}
</style>
