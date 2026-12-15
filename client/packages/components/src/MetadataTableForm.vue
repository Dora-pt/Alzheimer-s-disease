<template>
  <div class="metadata-form">
    <template v-for="(section, sectionIndex) in viewSections" :key="section.code">
      <table v-if="section.table" class="metadata-table">
        <colgroup>
          <col
            v-for="(column, columnIndex) in section.table.columns"
            :key="columnIndex"
            :style="{ width: column.width }"
          />
        </colgroup>
        <thead v-if="section.table.headerRows.length && (repeatHeader || sectionIndex === 0)">
          <tr v-for="(row, rowIndex) in section.table.headerRows" :key="rowIndex">
            <th
              v-for="(cell, cellIndex) in row"
              :key="cellIndex"
              :colspan="cell.colspan ?? 1"
              :rowspan="cell.rowspan ?? 1"
            >
              {{ cell.text ?? '' }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="(row, rowIndex) in section.table.rows"
            :key="rowIndex"
            :class="{ 'row-subhead': isSubhead(row) }"
          >
            <template v-for="(cell, cellIndex) in row.cells" :key="cellIndex">
              <td v-if="cell.itemDef" :colspan="cell.colspan ?? 1" class="cell-control">
                <div v-show="isVisible(cell.itemDef)" class="cell-inner">
                  <slot
                    name="control"
                    :item="cell.itemDef"
                    :value="modelValue[cell.itemDef.code]"
                    :update="(value: unknown) => updateAnswer(cell.itemDef!.code, value)"
                  >
                    <span class="missing-control">未提供条目控件</span>
                  </slot>
                </div>
              </td>
              <td
                v-else-if="cell.text"
                :colspan="cell.colspan ?? 1"
                :class="{
                  'cell-note': (cell.colspan ?? 1) >= 3,
                  'cell-code': cellIndex === 0 && (cell.colspan ?? 1) === 1,
                  'cell-text': (cell.colspan ?? 1) < 3
                }"
              >
                {{ cell.text }}
              </td>
              <td v-else :colspan="cell.colspan ?? 1" class="cell-empty">
                <span
                  v-if="showScorePlaceholder && rowHasItem(row) && cellIndex === row.cells.length - 1"
                  class="score-box"
                  aria-hidden="true"
                />
              </td>
            </template>
          </tr>
        </tbody>
      </table>

      <section v-else class="plain-section">
        <h3>{{ section.title }}</h3>
        <p v-if="section.instruction" class="instruction">
          {{ section.instruction }}
        </p>
        <div
          v-for="item in section.items"
          v-show="isVisible(item)"
          :key="item.code"
          class="plain-row"
        >
          <label class="plain-label">
            {{ item.label }}
            <span v-if="item.required" class="required">*</span>
          </label>
          <slot
            name="control"
            :item="item"
            :value="modelValue[item.code]"
            :update="(value: unknown) => updateAnswer(item.code, value)"
          >
            <span class="missing-control">未提供条目控件</span>
          </slot>
        </div>
      </section>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { ScaleDefinition, ScaleItem, TableCell } from '@r4/renderer'

export type AnswerMap = Record<string, unknown>

type ViewCell = TableCell & { itemDef?: ScaleItem }
type ViewRow = { cells: ViewCell[] }
type ViewTable = {
  headerRows: TableCell[][]
  columns: { width: string }[]
  rows: ViewRow[]
}

const props = withDefaults(
  defineProps<{
    definition: ScaleDefinition
    modelValue: AnswerMap
    isItemVisible?: (item: ScaleItem) => boolean
    repeatHeader?: boolean
    showScorePlaceholder?: boolean
  }>(),
  {
    isItemVisible: () => true,
    repeatHeader: false,
    showScorePlaceholder: true
  }
)

const emit = defineEmits<{
  (event: 'update:modelValue', value: AnswerMap): void
}>()

defineSlots<{
  control(props: { item: ScaleItem; value: unknown; update: (value: unknown) => void }): unknown
}>()

const itemsByCode = computed(() => {
  const map = new Map<string, ScaleItem>()
  for (const section of props.definition.sections) {
    for (const item of section.items) map.set(item.code, item)
  }
  return map
})

const viewSections = computed(() =>
  props.definition.sections.map((section) => {
    const table = section.layout?.mode === 'table' ? section.layout.table : undefined
    return {
      code: section.code,
      title: section.title,
      instruction: section.instruction,
      items: section.items,
      table: table
        ? {
            headerRows: table.headerRows ?? [],
            columns: table.columns ?? [],
            rows: table.rows.map((row) => ({
              cells: row.cells.map((cell) => ({
                ...cell,
                itemDef: cell.item ? itemsByCode.value.get(cell.item) : undefined
              }))
            }))
          } satisfies ViewTable
        : undefined
    }
  })
)

const updateAnswer = (itemCode: string, value: unknown) => {
  emit('update:modelValue', { ...props.modelValue, [itemCode]: value })
}

const isVisible = (item: ScaleItem) => props.isItemVisible(item)
const rowHasItem = (row: ViewRow) => row.cells.some((cell) => !!cell.itemDef)
const isSubhead = (row: ViewRow) =>
  !rowHasItem(row) && (row.cells[0]?.colspan ?? 1) <= 2
</script>

<style scoped>
.metadata-form {
  overflow-x: auto;
}

.metadata-table {
  width: 100%;
  min-width: 620px;
  border-collapse: collapse;
  table-layout: fixed;
  font-family: var(--font-serif, serif);
  font-size: var(--paper-font, 15px);
  color: #1a2523;
  background: #fff;
}

.metadata-table + .metadata-table {
  margin-top: -1px;
}

.metadata-table th,
.metadata-table td {
  padding: 9px 12px;
  border: 1px solid #98a4a6;
  vertical-align: middle;
  text-align: left;
  font-weight: 400;
  line-height: 1.6;
}

.metadata-table thead th {
  position: sticky;
  top: 0;
  z-index: 2;
  height: 40px;
  background: #f0f5f3;
  color: #123f3a;
  font-family: var(--font-ui, sans-serif);
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.08em;
  text-align: center;
}

.metadata-table tbody tr:hover td {
  background: #fbfcfb;
}

.metadata-table tbody tr.row-subhead td {
  background: #f1f6f4;
  color: #24524c;
  font-weight: 700;
}

.metadata-table tbody tr.row-subhead:hover td {
  background: #ecf3f0;
}

.cell-code {
  width: 8%;
  color: #33413d;
  text-align: center;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.cell-text,
.cell-note {
  white-space: pre-line;
}

.cell-note {
  padding: 10px 14px;
  background: #f7f9f8;
  color: #47544f;
  font-size: 0.94em;
  line-height: 1.7;
}

.cell-empty {
  text-align: center;
}

.score-box {
  display: inline-block;
  width: 16px;
  height: 16px;
  border: 1.5px solid #8b9794;
  border-radius: 2px;
  background: #fff;
}

.cell-control {
  background: #fff;
}

/* 去掉左右内边距，让「正确 / 错误」两个选项与表头列严格对齐 */
.cell-control:has(.radio-group) {
  padding-left: 0;
  padding-right: 0;
}

.cell-inner {
  display: flex;
  align-items: center;
  gap: 6px;
}

.cell-inner :deep(.options) {
  width: 100%;
}

.plain-section {
  margin: 20px 0;
}

.plain-section h3 {
  font-size: 16px;
}

.instruction {
  margin: 6px 0 10px;
  color: var(--ink-500, #52615c);
  font-size: 13px;
}

.plain-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 0;
  border-bottom: 1px dashed var(--line, #d8dfdc);
}

.plain-label {
  font-weight: 600;
}

.required {
  color: var(--danger, #b42318);
}

.missing-control {
  color: var(--danger, #b42318);
  font-size: 12px;
}
</style>
