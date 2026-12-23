<template>
  <div ref="rootRef" class="metadata-form">
    <div v-if="isCollapsible" class="collapse-bar">
      <p class="collapse-summary">
        共 {{ sectionStats.length }} 个部分 · 已填完
        <strong>{{ completedCount }} / {{ sectionStats.length }}</strong>
      </p>
      <div class="collapse-actions">
        <button type="button" class="collapse-btn" @click="expandAll">展开全部</button>
        <button type="button" class="collapse-btn" @click="collapseAll">收起全部</button>
      </div>
    </div>

    <section
      v-for="(section, sectionIndex) in viewSections"
      :key="section.code"
      class="form-section"
      :class="{
        'is-collapsible': isCollapsible,
        'is-collapsed': isCollapsible && !isOpen(section.code)
      }"
    >
      <button
        v-if="isCollapsible"
        type="button"
        class="section-toggle"
        :aria-expanded="isOpen(section.code)"
        @click="toggleSection(section.code)"
      >
        <span class="toggle-chevron" aria-hidden="true" />
        <span class="toggle-index">{{ sectionIndex + 1 }}</span>
        <span class="toggle-title">{{ section.title || `第 ${sectionIndex + 1} 部分` }}</span>
        <span
          class="toggle-progress"
          :class="{
            'is-done': sectionStats[sectionIndex]?.complete,
            'is-empty': sectionStats[sectionIndex]?.empty
          }"
        >
          <template v-if="sectionStats[sectionIndex]?.complete">已完成</template>
          <template v-else-if="sectionStats[sectionIndex]?.empty">无需填写</template>
          <template v-else>
            已填 {{ sectionStats[sectionIndex]?.answered }} / {{ sectionStats[sectionIndex]?.total }}
          </template>
        </span>
      </button>

      <div v-show="!isCollapsible || isOpen(section.code)" class="section-body">
        <table v-if="section.table" class="metadata-table">
          <colgroup>
            <col
              v-for="(column, columnIndex) in section.table.columns"
              :key="columnIndex"
              :style="{ width: column.width }"
            />
          </colgroup>
          <thead
            v-if="
              section.table.headerRows.length &&
              (repeatHeader || sectionIndex === 0 || isCollapsible)
            "
          >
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
            <template v-for="(row, rowIndex) in section.table.rows" :key="rowIndex">
              <tr
                v-if="isRowVisible(row)"
                :class="{ 'row-subhead': isSubhead(row) }"
              >
                <template v-for="(cell, cellIndex) in row.cells" :key="cellIndex">
                  <td
                    v-if="cell.itemDef"
                    :colspan="cell.colspan ?? 1"
                    class="cell-control"
                    :class="{ 'is-focused': focusedCode === cell.itemDef.code }"
                    :data-item-code="cell.itemDef.code"
                  >
                    <div v-show="isVisible(cell.itemDef)" class="cell-inner">
                      <slot
                        name="control"
                        :item="cell.itemDef"
                        :value="modelValue[cell.itemDef.code]"
                        :in-table="true"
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
                    <svg
                      v-if="isPentagonFigure(cell.text)"
                      class="cell-figure"
                      viewBox="0 0 160 104"
                      role="img"
                      :aria-label="cell.text"
                    >
                      <polygon
                        points="16,44 42,22 66,36 60,64 26,64"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.6"
                        stroke-linejoin="round"
                      />
                      <polygon
                        points="62,28 98,30 106,62 78,74 56,54"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.6"
                        stroke-linejoin="round"
                      />
                    </svg>
                    <template v-else>
                      <div
                        v-for="(line, lineIndex) in cellLines(cell.text)"
                        :key="lineIndex"
                        :class="{
                          'cell-line-lead': lineIndex > 0 && cellLines(cell.text).length > 1
                        }"
                      >
                        {{ line }}
                      </div>
                    </template>
                  </td>
                  <td v-else :colspan="cell.colspan ?? 1" class="cell-empty">
                    <span
                      v-if="
                        showScorePlaceholder &&
                        rowHasItem(row) &&
                        cellIndex === row.cells.length - 1
                      "
                      class="score-box"
                      aria-hidden="true"
                    />
                  </td>
                </template>
              </tr>
            </template>
          </tbody>
        </table>

        <section v-else class="plain-section">
          <h3 v-if="!isCollapsible">{{ section.title }}</h3>
          <p v-if="section.instruction" class="instruction">
            {{ section.instruction }}
          </p>
          <div
            v-for="item in section.items"
            v-show="isVisible(item)"
            :key="item.code"
            class="plain-row"
            :class="{ 'is-focused': focusedCode === item.code }"
            :data-item-code="item.code"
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
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import { isEmptyAnswer, type ScaleDefinition, type ScaleItem, type TableCell } from '@r4/renderer'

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
    collapsible?: boolean
  }>(),
  {
    isItemVisible: () => true,
    repeatHeader: false,
    showScorePlaceholder: true,
    collapsible: true
  }
)

const emit = defineEmits<{
  (event: 'update:modelValue', value: AnswerMap): void
}>()

defineSlots<{
  control(props: {
    item: ScaleItem
    value: unknown
    inTable?: boolean
    update: (value: unknown) => void
  }): unknown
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

const isCollapsible = computed(() => props.collapsible && viewSections.value.length > 1)
const isVisible = (item: ScaleItem) => props.isItemVisible(item)

const sectionStats = computed(() =>
  viewSections.value.map((section) => {
    const visible = section.items.filter((item) => isVisible(item))
    const required = visible.filter((item) => item.required)
    const pool = required.length > 0 ? required : visible
    const answered = pool.filter(
      (item) => !isEmptyAnswer(item, props.modelValue[item.code])
    ).length
    const total = pool.length
    return {
      code: section.code,
      answered,
      total,
      complete: total > 0 && answered === total,
      empty: total === 0
    }
  })
)

const completedCount = computed(
  () => sectionStats.value.filter((stat) => stat.complete).length
)

const openSections = reactive<Record<string, boolean>>({})
for (const stat of sectionStats.value) {
  openSections[stat.code] = stat.total > 0 && !stat.complete
}

const isOpen = (code: string) => !isCollapsible.value || openSections[code] !== false

const toggleSection = (code: string) => {
  openSections[code] = !isOpen(code)
}

const expandAll = () => {
  for (const stat of sectionStats.value) openSections[stat.code] = true
}

const collapseAll = () => {
  for (const stat of sectionStats.value) openSections[stat.code] = false
}

const expandIncomplete = () => {
  for (const stat of sectionStats.value) {
    openSections[stat.code] = stat.total > 0 && !stat.complete
  }
}

const rootRef = ref<HTMLElement | null>(null)
const focusedCode = ref('')
let focusTimer: ReturnType<typeof setTimeout> | undefined

const focusItem = async (code: string) => {
  const section = viewSections.value.find((entry) =>
    entry.table
      ? entry.table.rows.some((row) => row.cells.some((cell) => cell.itemDef?.code === code))
      : entry.items.some((item) => item.code === code)
  )
  if (!section) return
  openSections[section.code] = true
  await nextTick()
  const escaped = code.replace(/["\\]/g, '\\$&')
  const target = rootRef.value?.querySelector<HTMLElement>(`[data-item-code="${escaped}"]`)
  if (!target) return
  target.scrollIntoView({ behavior: 'smooth', block: 'center' })
  focusedCode.value = code
  if (focusTimer) clearTimeout(focusTimer)
  focusTimer = setTimeout(() => {
    if (focusedCode.value === code) focusedCode.value = ''
  }, 2600)
}

defineExpose({ expandAll, collapseAll, expandIncomplete, focusItem })

const updateAnswer = (itemCode: string, value: unknown) => {
  emit('update:modelValue', { ...props.modelValue, [itemCode]: value })
}

const rowHasItem = (row: ViewRow) => row.cells.some((cell) => !!cell.itemDef)
const isRowVisible = (row: ViewRow) => {
  const itemCells = row.cells.filter((cell) => cell.itemDef)
  return itemCells.length === 0 || itemCells.some((cell) => isVisible(cell.itemDef!))
}
const isSubhead = (row: ViewRow) =>
  !rowHasItem(row) && (row.cells[0]?.colspan ?? 1) <= 2
const cellLines = (text: string) => text.split('\n')
const isPentagonFigure = (text: string) => text.startsWith('（图示：')
</script>

<style scoped>
.metadata-form {
  overflow-x: auto;
}

.collapse-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.collapse-summary {
  color: var(--ink-500, #52615c);
  font-size: 13px;
}

.collapse-summary strong {
  color: var(--ink-900, #1a2523);
  font-variant-numeric: tabular-nums;
}

.collapse-actions {
  display: flex;
  gap: 8px;
}

.collapse-btn {
  padding: 4px 12px;
  border: 1px solid #c6d6d1;
  border-radius: 7px;
  background: #fff;
  color: var(--brand-800, #0d4f48);
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}

.collapse-btn:hover {
  background: #eef6f4;
  border-color: #9dc0b8;
}

.form-section.is-collapsible {
  border: 1px solid #cfdcd8;
  border-radius: 10px;
  background: #fff;
  overflow: hidden;
}

.form-section.is-collapsible + .form-section.is-collapsible {
  margin-top: 12px;
}

.section-toggle {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 11px 14px;
  border: 0;
  background: #f3f9f7;
  color: #1a2523;
  font-family: var(--font-serif, serif);
  font-size: 15px;
  font-weight: 600;
  text-align: left;
  cursor: pointer;
}

.section-toggle:hover {
  background: #e8f3f0;
}

.form-section.is-collapsed .section-toggle {
  border-bottom: 0;
}

.toggle-chevron {
  flex: none;
  width: 6px;
  height: 6px;
  margin-right: 2px;
  border-right: 2px solid var(--brand-700, #11645b);
  border-bottom: 2px solid var(--brand-700, #11645b);
  transform: rotate(-45deg);
  transition: transform 0.15s ease;
}

.section-toggle[aria-expanded='true'] .toggle-chevron {
  transform: rotate(45deg);
}

.toggle-index {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--brand-700, #11645b);
  color: #fff;
  font-family: var(--font-sans, system-ui, sans-serif);
  font-size: 12px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.toggle-title {
  flex: 1 1 auto;
  min-width: 0;
}

.toggle-progress {
  flex: none;
  padding: 2px 10px;
  border-radius: 99px;
  background: #fff;
  border: 1px solid #c6d6d1;
  color: var(--ink-500, #52615c);
  font-family: var(--font-sans, system-ui, sans-serif);
  font-size: 12px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.toggle-progress.is-done {
  border-color: #9dc0b8;
  background: #e3f2ee;
  color: var(--brand-800, #0d4f48);
}

.toggle-progress.is-empty {
  border-color: #dde5e2;
  background: #f6f8f7;
  color: var(--ink-400, #6f7d78);
}

.form-section.is-collapsible .section-body {
  padding: 10px;
  border-top: 1px solid #dbe6e2;
}

.form-section.is-collapsible .plain-section {
  margin: 0;
  padding: 4px 2px;
}

.form-section:not(.is-collapsible) + .form-section:not(.is-collapsible) .metadata-table {
  margin-top: -1px;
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

.metadata-table th,
.metadata-table td {
  padding: 7px 10px;
  border: 1px solid #6c7779;
  vertical-align: middle;
  text-align: left;
  font-weight: 400;
  line-height: 1.6;
}

.metadata-table thead th {
  position: sticky;
  top: 0;
  z-index: 2;
  height: 38px;
  background: #fff;
  color: #1a2523;
  font-family: var(--font-serif, serif);
  font-size: inherit;
  font-weight: 400;
  letter-spacing: 0;
  text-align: center;
}

.metadata-table tbody tr.row-subhead td {
  font-weight: 400;
}

.cell-code {
  width: 8%;
  color: #1a2523;
  text-align: center;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.cell-text,
.cell-note {
  white-space: pre-line;
}

.cell-note {
  padding: 8px 12px;
  background: #fff;
  color: #1a2523;
  font-size: inherit;
  line-height: 1.7;
}

.cell-line-lead {
  margin-top: 4px;
  font-size: 1.5em;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.cell-figure {
  display: block;
  width: 100%;
  max-width: 180px;
  height: auto;
  color: #1a2523;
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

/* 去掉内边距，让「1 / 0」选项格与表头列严格对齐 */
.cell-control:has(.radio-group) {
  padding: 0;
}

.cell-inner {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 100%;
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
  padding: 10px 6px;
  border-bottom: 1px dashed var(--line, #d8dfdc);
  border-radius: 6px;
}

.is-focused {
  animation: item-focus-flash 2.6s ease-out;
}

@keyframes item-focus-flash {
  0%,
  55% {
    background: #fff3cf;
    box-shadow: inset 0 0 0 3px #e2a126;
  }
  100% {
    box-shadow: inset 0 0 0 0 rgba(226, 161, 38, 0);
  }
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

@media (max-width: 720px) {
  .section-toggle {
    flex-wrap: wrap;
    row-gap: 4px;
  }
  .toggle-title {
    flex-basis: calc(100% - 60px);
  }
}
</style>
