<template>
  <article
    class="paper"
    :class="[
      fontSize === 'large' ? 'text-large' : 'text-normal',
      { 'is-readonly': readonly, 'has-locked-items': !readonly && lockedSet.size > 0 }
    ]"
  >
    <header class="paper-head">
      <div>
        <p class="paper-kicker">{{ kicker || definition.scaleCode }}</p>
        <h3 class="paper-title">{{ definition.name }}</h3>
        <p v-if="subtitle" class="paper-sub">{{ subtitle }}</p>
      </div>
      <div class="paper-meta">
        <span class="paper-code">{{ definition.scaleCode }}</span>
        <span>v{{ definition.version }}</span>
        <span>{{ itemTotal }} 项</span>
      </div>
    </header>

    <MetadataTableForm
      ref="formRef"
      :model-value="modelValue"
      :definition="definition"
      :is-item-visible="isItemVisible"
      :show-score-placeholder="!readonly"
      @update:model-value="emit('update:modelValue', $event)"
    >
      <template #control="{ item, value, update, inTable }">
        <ItemControl
          :item="item"
          :model-value="value"
          :disabled="readonly || lockedSet.has(item.code)"
          :variant="inTable ? 'paper-table' : 'default'"
          @update:model-value="update"
        />
      </template>
    </MetadataTableForm>

    <slot name="footer" />
  </article>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { collectItems, type AnswerMap, type ScaleDefinition, type ScaleItem } from '@r4/renderer'
import { MetadataTableForm } from '@r4/components'
import ItemControl from './ItemControl.vue'

const props = withDefaults(
  defineProps<{
    definition: ScaleDefinition
    modelValue: AnswerMap
    isItemVisible: (item: ScaleItem) => boolean
    fontSize?: 'normal' | 'large'
    kicker?: string
    subtitle?: string
    readonly?: boolean
    lockedItemCodes?: string[]
  }>(),
  { fontSize: 'normal', kicker: '', subtitle: '', readonly: false, lockedItemCodes: () => [] }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: AnswerMap): void
}>()

const itemTotal = computed(() => collectItems(props.definition).length)
const lockedSet = computed(() => new Set(props.lockedItemCodes))

const formRef = ref<{
  expandIncomplete: () => void
  focusItem: (code: string) => void
} | null>(null)

defineExpose({
  expandIncomplete: () => formRef.value?.expandIncomplete(),
  focusItem: (code: string) => formRef.value?.focusItem(code)
})
</script>

<style scoped>
.paper {
  --paper-font: 15px;
  max-width: 1000px;
  padding: clamp(24px, 3.6vw, 44px);
  background: var(--paper);
  border: 1px solid #e3e9e6;
  border-radius: 14px;
  box-shadow:
    0 24px 56px -32px rgba(9, 45, 43, 0.35),
    0 2px 8px rgba(9, 45, 43, 0.05);
}

.paper.text-large {
  --paper-font: 19px;
}

.paper.is-readonly {
  background: #fbfcfb;
}

.paper.is-readonly :deep(.cell-inner) {
  pointer-events: none;
  opacity: 0.82;
}

.paper.has-locked-items :deep(.option:has(input:disabled)) {
  cursor: not-allowed;
  border-color: #d6dedb;
  background: #f4f7f6;
  color: #5c6a66;
  box-shadow: none;
}

.paper.has-locked-items :deep(.option:has(input:disabled).checked) {
  border-color: #9fb3ae;
  background: #e9f0ee;
  color: #2f3d39;
}

.paper.has-locked-items :deep(.text-input:disabled) {
  background: #f4f7f6;
  color: #5c6a66;
  cursor: not-allowed;
}

.paper-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding-bottom: 16px;
  margin-bottom: 18px;
  border-bottom: 2px solid var(--brand-900);
}

.paper-kicker {
  color: var(--brand-700);
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 0.16em;
}

.paper-title {
  margin-top: 6px;
  font-family: var(--font-serif);
  font-size: 25px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--ink-900);
}

.paper-sub {
  margin-top: 3px;
  font-family: var(--font-serif);
  font-size: 11.5px;
  letter-spacing: 0.05em;
  color: var(--ink-400);
}

.paper-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  padding-bottom: 3px;
  color: var(--ink-400);
  font-size: 12px;
  white-space: nowrap;
}

.paper-code {
  padding: 3px 8px;
  border: 1px solid var(--line);
  border-radius: 5px;
  background: #f7f9f8;
  color: var(--ink-700);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11px;
  letter-spacing: 0.04em;
}

@media (max-width: 720px) {
  .paper {
    padding: 18px 14px;
  }
  .paper-head {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }
}
</style>
