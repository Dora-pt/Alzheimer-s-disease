<template>
  <div v-if="item.type === 'radio'" class="options">
    <label v-for="option in item.options ?? []" :key="option.code" class="option">
      <input
        type="radio"
        :name="item.code"
        :checked="modelValue === option.code"
        @change="emit('update:modelValue', option.code)"
      />
      {{ option.label }}
    </label>
  </div>

  <div v-else-if="item.type === 'checkbox'" class="options">
    <label v-for="option in item.options ?? []" :key="option.code" class="option">
      <input
        type="checkbox"
        :checked="isChecked(option.code)"
        @change="toggleCheck(option.code)"
      />
      {{ option.label }}
    </label>
  </div>

  <input
    v-else-if="item.type === 'number'"
    type="number"
    :min="item.min"
    :max="item.max"
    :step="numberStep"
    :value="textValue"
    @input="onInput"
  />

  <textarea
    v-else-if="item.type === 'text'"
    :value="textValue"
    rows="3"
    @input="onInput"
  />

  <input
    v-else-if="item.type === 'date'"
    type="date"
    :value="textValue"
    @input="onInput"
  />

  <input
    v-else-if="item.type === 'time'"
    type="time"
    :value="textValue"
    @input="onInput"
  />

  <table v-else-if="item.type === 'matrix'" class="matrix">
    <thead>
      <tr>
        <th />
        <th v-for="col in matrixConfig.cols" :key="col.code">
          {{ col.label }}
        </th>
      </tr>
    </thead>
    <tbody>
      <tr v-for="row in matrixConfig.rows" :key="row.code">
        <th>{{ row.label }}</th>
        <td v-for="col in matrixConfig.cols" :key="col.code">
          <input
            type="text"
            :value="matrixValue(row.code, col.code)"
            @input="onMatrixInput(row.code, col.code, $event)"
          />
        </td>
      </tr>
    </tbody>
  </table>

  <div v-else-if="item.type === 'timer'" class="timer-wrap">
    <Timer20s
      :duration-sec="timerDuration"
      @update:model-value="emit('update:modelValue', $event)"
    />
    <span class="hint">已记录 {{ textValue || 0 }} 秒</span>
  </div>

  <div v-else-if="item.type === 'card'" class="card-wrap">
    <CardViewer :label="item.label" />
    <textarea
      :value="textValue"
      rows="2"
      placeholder="输入受试者作答"
      @input="onInput"
    />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { ScaleItem } from '@r4/renderer'
import { CardViewer, Timer20s } from '@r4/components'

type MatrixRow = { code: string; label: string }
type MatrixConfig = { rows?: MatrixRow[]; cols?: MatrixRow[] }

const props = defineProps<{
  item: ScaleItem
  modelValue: unknown
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: unknown): void
}>()

const textValue = computed(() => {
  const value = props.modelValue
  return value === undefined || value === null ? '' : String(value)
})

const numberStep = computed(() => {
  const decimals = props.item.decimals ?? 0
  return decimals > 0 ? String(10 ** -decimals) : '1'
})

const onInput = (event: Event) => {
  const target = event.target as HTMLInputElement | HTMLTextAreaElement
  emit('update:modelValue', target.value)
}

const isChecked = (optionCode: string): boolean => {
  const value = props.modelValue
  return Array.isArray(value) && value.includes(optionCode)
}

const toggleCheck = (optionCode: string) => {
  const list = Array.isArray(props.modelValue) ? [...props.modelValue] : []
  const index = list.indexOf(optionCode)
  if (index >= 0) list.splice(index, 1)
  else list.push(optionCode)
  emit('update:modelValue', list)
}

const matrixConfig = computed(() => {
  const config = (props.item.pluginConfig ?? {}) as MatrixConfig
  return { rows: config.rows ?? [], cols: config.cols ?? [] }
})

const matrixValue = (rowCode: string, colCode: string): string => {
  const value = props.modelValue as Record<string, Record<string, string>> | undefined
  return value?.[rowCode]?.[colCode] ?? ''
}

const onMatrixInput = (rowCode: string, colCode: string, event: Event) => {
  const target = event.target as HTMLInputElement
  const current = { ...((props.modelValue as Record<string, Record<string, string>> | undefined) ?? {}) }
  const row = { ...(current[rowCode] ?? {}) }
  row[colCode] = target.value
  current[rowCode] = row
  emit('update:modelValue', current)
}

const timerDuration = computed(() => {
  const config = (props.item.pluginConfig ?? {}) as { durationSec?: number }
  return config.durationSec ?? 20
})
</script>

<style scoped>
.options { display: flex; gap: 1rem; flex-wrap: wrap; }
.option { display: inline-flex; gap: 0.25rem; align-items: center; }
.matrix { border-collapse: collapse; }
.matrix th, .matrix td { border: 1px solid #dee2e6; padding: 0.25rem 0.5rem; }
.matrix input { width: 4rem; }
.timer-wrap, .card-wrap { display: flex; flex-direction: column; gap: 0.5rem; }
.hint { color: #868e96; font-size: 0.85rem; }
</style>
