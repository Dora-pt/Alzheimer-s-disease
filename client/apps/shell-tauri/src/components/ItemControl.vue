<template>
  <div
    v-if="item.type === 'radio'"
    class="options"
    :class="{
      'radio-group': variant === 'paper-table' || (item.options?.length ?? 0) <= 2,
      'radio-plain-multi': variant !== 'paper-table' && (item.options?.length ?? 0) > 2,
      'paper-radio': variant === 'paper-table',
      'paper-radio-multi': variant === 'paper-table' && (item.options?.length ?? 0) > 2
    }"
  >
    <label
      v-for="option in item.options ?? []"
      :key="option.code"
      class="option"
      :class="{ checked: modelValue === option.code }"
    >
      <input
        type="radio"
        :name="item.code"
        :checked="modelValue === option.code"
        :disabled="disabled"
        :aria-label="option.label"
        @change="emit('update:modelValue', option.code)"
      />
      <template v-if="variant === 'paper-table'">
        <span class="paper-digit">{{ paperDisplay(option) }}</span>
      </template>
      <template v-else>
        <span class="mark" aria-hidden="true" />
        <span class="option-label">{{ option.label }}</span>
      </template>
    </label>
  </div>

  <div v-else-if="item.type === 'checkbox'" class="options checkbox-group">
    <label
      v-for="option in item.options ?? []"
      :key="option.code"
      class="option"
      :class="{ checked: isChecked(option.code) }"
    >
      <input
        type="checkbox"
        :checked="isChecked(option.code)"
        :disabled="disabled"
        @change="toggleCheck(option.code)"
      />
      <span class="mark square" aria-hidden="true" />
      <span class="option-label">{{ option.label }}</span>
    </label>
  </div>

  <div v-else-if="item.type === 'number'" class="number-wrap">
    <input
      class="text-input number-input"
      type="number"
      :min="item.min"
      :max="item.max"
      :step="numberStep"
      :value="textValue"
      :disabled="disabled"
      @input="onInput"
    />
    <span v-if="item.unit" class="unit">{{ item.unit }}</span>
  </div>

  <textarea
    v-else-if="item.type === 'text'"
    class="text-input text-area"
    :value="textValue"
    rows="3"
    :disabled="disabled"
    @input="onInput"
  />

  <input
    v-else-if="item.type === 'date'"
    class="text-input"
    type="date"
    :value="textValue"
    :disabled="disabled"
    @input="onInput"
  />

  <input
    v-else-if="item.type === 'time'"
    class="text-input"
    type="time"
    :value="textValue"
    :disabled="disabled"
    @input="onInput"
  />

  <div v-else-if="item.type === 'matrix'" class="matrix-scroll">
    <table class="matrix" :class="{ 'sticky-first': matrixConfig.stickyFirstColumn }">
      <colgroup v-if="matrixConfig.columnWidths.length">
        <col v-for="(width, index) in matrixConfig.columnWidths" :key="index" :style="{ width }" />
      </colgroup>
      <thead>
        <tr v-for="(headerRow, rowIndex) in matrixConfig.headerRows" :key="rowIndex">
          <th
            v-for="(cell, cellIndex) in headerRow"
            :key="cellIndex"
            :colspan="cell.colspan"
            :rowspan="cell.rowspan"
          >
            {{ cell.text }}
          </th>
        </tr>
      </thead>
      <tbody>
        <template v-for="(row, rowIndex) in matrixConfig.rows" :key="row.code">
          <tr v-if="matrixGroupAt(rowIndex)" class="matrix-group">
            <th :colspan="matrixConfig.cols.length + 1">
              {{ matrixGroupAt(rowIndex)?.label }}
            </th>
          </tr>
          <tr>
            <th>{{ row.label }}</th>
            <td v-for="col in matrixConfig.cols" :key="col.code">
              <input
                v-if="matrixConfig.cellType === 'radio'"
                type="radio"
                :name="`${item.code}-${row.code}`"
                :checked="matrixRadioChecked(row.code, col.code)"
                :disabled="disabled"
                :aria-label="`${row.label}：${col.label}`"
                @change="onMatrixRadio(row.code, col.code)"
              />
              <input
                v-else-if="matrixConfig.cellType === 'checkbox'"
                type="checkbox"
                :checked="matrixCheckboxChecked(row.code, col.code)"
                :disabled="disabled"
                :aria-label="`${row.label}：${col.label}`"
                @change="onMatrixCheckbox(row.code, col.code, $event)"
              />
              <input
                v-else
                class="text-input"
                :type="matrixConfig.cellType === 'number' ? 'number' : 'text'"
                :value="matrixValue(row.code, col.code)"
                :disabled="disabled"
                :aria-label="`${row.label}：${col.label}`"
                @input="onMatrixInput(row.code, col.code, $event)"
              />
            </td>
          </tr>
        </template>
      </tbody>
    </table>
  </div>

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
      class="text-input text-area"
      :value="textValue"
      rows="2"
      placeholder="输入受试者作答"
      :disabled="disabled"
      @input="onInput"
    />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type {
  MatrixAxisItem,
  MatrixHeaderCell,
  MatrixPluginConfig,
  MatrixRowGroup,
  ScaleItem
} from '@r4/renderer'
import { CardViewer, Timer20s } from '@r4/components'

const props = withDefaults(
  defineProps<{
    item: ScaleItem
    modelValue: unknown
    disabled?: boolean
    variant?: 'default' | 'paper-table'
  }>(),
  { disabled: false, variant: 'default' }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: unknown): void
}>()

const textValue = computed(() => {
  const value = props.modelValue
  return value === undefined || value === null ? '' : String(value)
})

const paperShowScore = computed(() => {
  const options = props.item.options ?? []
  if (!options.length) return false
  if (options.some((option) => typeof option.score !== 'number')) return false
  const scores = options.map((option) => option.score as number)
  if (scores.every((score) => score === scores[0])) return false
  return scores[0] > 0
})

const paperDisplay = (option: { label: string; score?: number }) =>
  paperShowScore.value ? String(option.score) : option.label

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
  const config = (props.item.pluginConfig ?? {}) as Partial<MatrixPluginConfig>
  const rows = config.rows ?? []
  const cols = config.cols ?? []
  const tableLayout = config.tableLayout
  const fallbackHeader: MatrixHeaderCell[][] = [
    [{ text: '项目' }, ...cols.map((col: MatrixAxisItem) => ({ text: col.label }))]
  ]
  return {
    rows,
    cols,
    cellType: config.cellType ?? 'text',
    headerRows: tableLayout?.headerRows ?? fallbackHeader,
    columnWidths: tableLayout?.columnWidths ?? [],
    stickyFirstColumn: tableLayout?.stickyFirstColumn ?? true,
    rowGroups: tableLayout?.rowGroups ?? []
  }
})

const matrixGroupAt = (rowIndex: number): MatrixRowGroup | undefined =>
  matrixConfig.value.rowGroups.find((group) => group.from === rowIndex)

const matrixValue = (rowCode: string, colCode: string): string => {
  const value = props.modelValue as Record<string, Record<string, unknown>> | undefined
  const cell = value?.[rowCode]?.[colCode]
  return cell === undefined || cell === null ? '' : String(cell)
}

const matrixRadioChecked = (rowCode: string, colCode: string): boolean => {
  const value = props.modelValue as Record<string, Record<string, unknown>> | undefined
  return value?.[rowCode]?.[colCode] === true
}

const matrixCheckboxChecked = (rowCode: string, colCode: string): boolean => {
  const value = props.modelValue as Record<string, Record<string, unknown>> | undefined
  return value?.[rowCode]?.[colCode] === true
}

const matrixRecord = (): Record<string, Record<string, unknown>> =>
  ({ ...((props.modelValue as Record<string, Record<string, unknown>> | undefined) ?? {}) })

const onMatrixRadio = (rowCode: string, colCode: string) => {
  const current = matrixRecord()
  current[rowCode] = { [colCode]: true }
  emit('update:modelValue', current)
}

const onMatrixCheckbox = (rowCode: string, colCode: string, event: Event) => {
  const current = matrixRecord()
  const row = { ...(current[rowCode] ?? {}) }
  const target = event.target as HTMLInputElement
  if (target.checked) row[colCode] = true
  else delete row[colCode]
  current[rowCode] = row
  emit('update:modelValue', current)
}

const onMatrixInput = (rowCode: string, colCode: string, event: Event) => {
  const target = event.target as HTMLInputElement
  const current = matrixRecord()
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
/* ---------- 选项组 ---------- */
.options {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.option {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  min-width: 82px;
  height: 34px;
  padding: 0 14px;
  border: 1px solid #c5cfcc;
  border-radius: 8px;
  background: #fff;
  color: #33413d;
  font-family: var(--font-ui);
  font-size: 13.5px;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease, color 0.15s ease,
    box-shadow 0.15s ease;
}

.option:hover {
  border-color: var(--brand-300);
  background: var(--brand-50);
}

.option:has(input:focus-visible) {
  outline: 2px solid var(--brand-500);
  outline-offset: 2px;
}

.option.checked {
  border-color: var(--brand-600);
  background: var(--brand-50);
  color: var(--brand-800);
  font-weight: 600;
  box-shadow: 0 0 0 2px rgba(20, 149, 138, 0.12);
}

.option input {
  position: absolute;
  opacity: 0;
  width: 1px;
  height: 1px;
}

.mark {
  flex: none;
  width: 15px;
  height: 15px;
  border: 1.5px solid #9aa6a3;
  border-radius: 50%;
  background: #fff;
  transition: border-color 0.15s ease, background-color 0.15s ease;
}

.option.checked .mark {
  border-color: var(--brand-600);
  background: var(--brand-600);
  box-shadow: inset 0 0 0 3px #fff;
}

.mark.square {
  border-radius: 4px;
}

.option.checked .mark.square {
  box-shadow: none;
  background:
    linear-gradient(45deg, transparent 44%, #fff 44%, #fff 56%, transparent 56%),
    linear-gradient(-45deg, transparent 44%, #fff 44%, #fff 56%, transparent 56%),
    var(--brand-600);
}

/* 表格中「正确 / 错误」两列合并为一个单元格，用 12:13 网格让选项各自对准表头列 */
.radio-group {
  display: grid;
  grid-template-columns: 12fr 13fr;
  gap: 0;
  justify-items: center;
}

/* 非表格的多选项单选（如 HAMD/HAMA 0–4 级）：按行排列、可换行，避免两列网格把长选项压成竖排 */
.options.radio-plain-multi {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.radio-plain-multi .option {
  justify-content: flex-start;
  height: auto;
  min-height: 34px;
  max-width: 100%;
  padding: 5px 14px;
  white-space: normal;
  text-align: left;
}

.radio-group .option {
  flex: none;
  min-width: 78px;
}

/* 纸质表格版式：与 PDF 一致，格内只印分值 1 / 0，整格可点选 */
.radio-group.paper-radio {
  width: 100%;
  height: 100%;
  justify-items: stretch;
}

/* 超过 2 个选项时按表头列宽等分，长选项文字换行不互相覆盖 */
.radio-group.paper-radio.paper-radio-multi {
  display: flex;
}

.paper-radio-multi .option {
  flex: 1 1 0;
  min-width: 0;
  width: auto;
  padding: 4px 4px;
  white-space: normal;
  word-break: break-word;
  overflow-wrap: anywhere;
  line-height: 1.35;
}

.paper-radio.paper-radio-multi .paper-digit {
  flex: 1 1 auto;
  min-width: 0;
  white-space: normal;
  word-break: break-word;
  overflow-wrap: anywhere;
  text-align: center;
  line-height: 1.35;
}

.paper-radio .option {
  min-width: 0;
  width: 100%;
  height: 100%;
  min-height: 36px;
  padding: 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  color: #1a2523;
  font-family: var(--font-serif, serif);
  font-size: var(--paper-font, 15px);
  font-weight: 400;
  box-shadow: none;
  transition: background-color 0.15s ease, color 0.15s ease, box-shadow 0.15s ease;
}

.paper-radio .paper-digit {
  line-height: 1;
  font-variant-numeric: tabular-nums;
}

.paper-radio .option + .option {
  border-left: 1px solid #6c7779;
}

.paper-radio .option:hover:not(.checked) {
  background: rgba(20, 149, 138, 0.1);
  color: var(--brand-800);
}

.paper-radio .option.checked {
  background: var(--brand-600);
  color: #fff;
  font-weight: 700;
  text-shadow: 0 1px 1px rgba(0, 0, 0, 0.18);
  box-shadow: inset 0 0 0 1.5px var(--brand-700);
}

.paper-radio .option:has(input:disabled) {
  cursor: default;
}

.paper-radio .option:has(input:disabled):hover:not(.checked) {
  background: transparent;
}

.paper-radio .option:has(input:focus-visible) {
  outline-offset: -3px;
}

.checkbox-group .option {
  min-width: 96px;
}

/* ---------- 输入控件 ---------- */
.text-input {
  width: 100%;
  min-height: 34px;
  padding: 6px 10px;
  border: 1px solid #c5cfcc;
  border-radius: 7px;
  background: #fff;
  color: var(--ink-900);
  font-family: var(--font-ui);
  font-size: 14px;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.text-input:focus {
  outline: none;
  border-color: var(--brand-500);
  box-shadow: 0 0 0 3px rgba(20, 149, 138, 0.13);
}

.text-area {
  min-height: 64px;
  padding: 8px 10px;
  resize: vertical;
  line-height: 1.65;
}

.number-wrap {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.number-input {
  width: 96px;
  font-variant-numeric: tabular-nums;
}

.unit {
  color: var(--ink-500);
  font-family: var(--font-ui);
  font-size: 13px;
}

/* ---------- 矩阵 ---------- */
.matrix {
  width: 100%;
  min-width: 560px;
  border-collapse: collapse;
  font-family: var(--font-ui);
  font-size: 13px;
}

.matrix-scroll {
  max-width: 100%;
  overflow-x: auto;
}

.matrix th,
.matrix td {
  border: 1px solid #d6dedb;
  padding: 5px 8px;
}

.matrix thead th {
  background: #f0f5f3;
  font-weight: 600;
}

.matrix tbody th {
  font-weight: 500;
  text-align: left;
  color: var(--ink-700);
}

.matrix input {
  width: 4.5rem;
}

.matrix input[type='radio'],
.matrix input[type='checkbox'] {
  width: 18px;
  height: 18px;
}

.matrix-group th {
  background: var(--brand-50);
  color: var(--brand-800);
  font-weight: 700;
}

.matrix.sticky-first th:first-child,
.matrix.sticky-first td:first-child {
  position: sticky;
  left: 0;
  z-index: 1;
  background: #fff;
}

.matrix.sticky-first thead th:first-child {
  z-index: 2;
  background: #f0f5f3;
}

/* ---------- 计时 / 图卡 ---------- */
.timer-wrap,
.card-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.hint {
  color: var(--ink-400);
  font-family: var(--font-ui);
  font-size: 12.5px;
}
</style>
