<template>
  <div class="mmse-form" :class="fontSize === 'large' ? 'text-large' : 'text-normal'">
    <header class="form-header">
      <h2>{{ definition?.name ?? 'MMSE 量表评估' }}</h2>
      <FontSizeSwitch v-model="fontSize" />
    </header>
    <p v-if="definition" class="meta">
      量表编码 {{ definition.scaleCode }} · 版本 {{ definition.version }} · 一期只保存原始答案，不计分、不展示分数
    </p>

    <div v-if="issues.length" class="alert">
      <p class="alert-title">
        元数据校验未通过，已阻止渲染：
      </p>
      <p v-for="issue in issues" :key="`${issue.code}-${issue.path}`">
        [{{ issue.code }}] {{ issue.path }}：{{ issue.message }}
      </p>
    </div>

    <template v-if="definition && !issues.length">
      <template v-for="section in viewSections" :key="section.code">
        <table v-if="section.table" class="layout-table">
          <colgroup>
            <col
              v-for="(column, columnIndex) in section.table.columns"
              :key="columnIndex"
              :style="{ width: column.width }"
            />
          </colgroup>
          <thead v-if="section.table.headerRows.length">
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
            <tr v-for="(row, rowIndex) in section.table.rows" :key="rowIndex">
              <template v-for="(cell, cellIndex) in row.cells" :key="cellIndex">
                <td v-if="cell.itemDef" :colspan="cell.colspan ?? 1" class="cell-control">
                  <div v-show="isVisible(cell.itemDef)" class="cell-inner">
                    <span v-if="cell.itemDef.required" class="required">*</span>
                    <ItemControl
                      :item="cell.itemDef"
                      :model-value="answers[cell.itemDef.code]"
                      @update:model-value="setAnswer(cell.itemDef.code, $event)"
                    />
                  </div>
                </td>
                <td v-else :colspan="cell.colspan ?? 1" class="cell-text">
                  {{ cell.text ?? '' }}
                </td>
              </template>
            </tr>
          </tbody>
        </table>

        <section v-else class="section">
          <h3>{{ section.title }}</h3>
          <p v-if="section.instruction" class="instruction">
            {{ section.instruction }}
          </p>

          <div
            v-for="item in section.items"
            v-show="isVisible(item)"
            :key="item.code"
            class="row"
          >
            <label class="label">
              {{ item.label }}
              <span v-if="item.required" class="required">*</span>
            </label>
            <ItemControl
              :item="item"
              :model-value="answers[item.code]"
              @update:model-value="setAnswer(item.code, $event)"
            />
          </div>
        </section>
      </template>

      <div class="actions">
        <button type="button" @click="submit">
          提交（一期不计分）
        </button>
        <span v-if="message" class="message">{{ message }}</span>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  validateScaleDefinition,
  type ScaleDefinition,
  type ScaleItem,
  type TableCell,
  type ValidationIssue
} from '@r4/renderer'
import { FontSizeSwitch } from '@r4/components'
import ItemControl from '../components/ItemControl.vue'

type AnswerMap = Record<string, unknown>

type ViewCell = TableCell & { itemDef?: ScaleItem }
type ViewRow = { cells: ViewCell[] }
type ViewTable = {
  headerRows: TableCell[][]
  columns: { width: string }[]
  rows: ViewRow[]
}

const SCALE_URL = `${import.meta.env.BASE_URL}scales/H2-MMSE.json`

const definition = ref<ScaleDefinition | null>(null)
const issues = ref<ValidationIssue[]>([])
const answers = ref<AnswerMap>({})
const message = ref('')
const fontSize = ref<'normal' | 'large'>('normal')

const setAnswer = (code: string, value: unknown) => {
  answers.value[code] = value
}

const itemsByCode = computed(() => {
  const map = new Map<string, ScaleItem>()
  for (const section of definition.value?.sections ?? []) {
    for (const item of section.items) map.set(item.code, item)
  }
  return map
})

// 表格版式：把 layout.rows 的控件格解析为条目定义，供模板直接渲染
const viewSections = computed(() =>
  (definition.value?.sections ?? []).map((section) => {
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

// showIf 的受控求值器：只支持文档规定的 <条目 运算符 值> 与 && || ()
type Token = { kind: 'id' | 'op' | 'lit' | 'paren' | 'logic'; text: string }

const TOKEN_RE = /\s*(&&|\|\||==|!=|<=|>=|[()<>]=?|'(?:[^'\\]|\\.)*'|"(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?|[A-Za-z_][A-Za-z0-9_.]*)/g

const tokenize = (expr: string): Token[] => {
  const tokens: Token[] = []
  let lastIndex = 0
  let match: RegExpExecArray | null
  TOKEN_RE.lastIndex = 0
  while ((match = TOKEN_RE.exec(expr)) !== null) {
    if (match.index !== lastIndex && expr.slice(lastIndex, match.index).trim() !== '') {
      throw new Error('showIf 含未识别片段')
    }
    lastIndex = TOKEN_RE.lastIndex
    const raw = match[1]
    if (raw === '&&' || raw === '||') tokens.push({ kind: 'logic', text: raw })
    else if (raw === '(' || raw === ')') tokens.push({ kind: 'paren', text: raw })
    else if (raw === '==' || raw === '!=' || raw === '<' || raw === '<=' || raw === '>' || raw === '>=') {
      tokens.push({ kind: 'op', text: raw })
    } else if (/^['"]/.test(raw)) tokens.push({ kind: 'lit', text: raw.slice(1, -1) })
    else if (/^-?\d/.test(raw)) tokens.push({ kind: 'lit', text: raw })
    else tokens.push({ kind: 'id', text: raw })
  }
  if (expr.slice(lastIndex).trim() !== '') throw new Error('showIf 含未识别片段')
  return tokens
}

const readAnswer = (code: string): string | null => {
  const value = answers.value[code]
  if (value === undefined || value === null || value === '') return null
  if (Array.isArray(value)) return value.join(',')
  return String(value)
}

const compare = (left: string | null, op: string, literal: string): boolean => {
  if (literal === 'null') {
    return op === '==' ? left === null : op === '!=' ? left !== null : false
  }
  if (op === '==') return left === literal
  if (op === '!=') return left !== literal
  if (left === null) return false
  const leftNum = Number(left)
  const rightNum = Number(literal)
  if (Number.isNaN(leftNum) || Number.isNaN(rightNum)) return false
  if (op === '<') return leftNum < rightNum
  if (op === '<=') return leftNum <= rightNum
  if (op === '>') return leftNum > rightNum
  return leftNum >= rightNum
}

const evaluateShowIf = (expr: string): boolean => {
  try {
    const tokens = tokenize(expr)
    let pos = 0
    const peek = () => tokens[pos]
    const next = () => tokens[pos++]

    const parsePrimary = (): boolean => {
      const token = peek()
      if (!token) throw new Error('表达式不完整')
      if (token.kind === 'paren' && token.text === '(') {
        next()
        const value = parseOr()
        if (peek()?.text !== ')') throw new Error('括号不匹配')
        next()
        return value
      }
      if (token.kind !== 'id') throw new Error('期望条目码')
      const code = next().text
      const op = next()
      if (!op || op.kind !== 'op') throw new Error('期望比较运算符')
      const literal = next()
      if (!literal || literal.kind !== 'lit') throw new Error('期望比较值')
      return compare(readAnswer(code), op.text, literal.text)
    }

    const parseAnd = (): boolean => {
      let value = parsePrimary()
      let look = peek()
      while (look?.kind === 'logic' && look.text === '&&') {
        next()
        const right = parsePrimary()
        value = value && right
        look = peek()
      }
      return value
    }

    const parseOr = (): boolean => {
      let value = parseAnd()
      let look = peek()
      while (look?.kind === 'logic' && look.text === '||') {
        next()
        const right = parseAnd()
        value = value || right
        look = peek()
      }
      return value
    }

    const result = parseOr()
    if (pos !== tokens.length) throw new Error('表达式有多余内容')
    return result
  } catch {
    return false
  }
}

const isVisible = (item: ScaleItem): boolean => {
  if (!item.showIf) return true
  return evaluateShowIf(item.showIf)
}

const isEmpty = (item: ScaleItem): boolean => {
  const value = answers.value[item.code]
  if (item.type === 'checkbox') return !Array.isArray(value) || value.length === 0
  if (item.type === 'matrix') {
    if (!value) return true
    return Object.values(value as Record<string, Record<string, string>>).every((row) =>
      Object.values(row).every((cell) => !cell)
    )
  }
  return value === undefined || value === null || String(value).trim() === ''
}

// VR-04：条件不成立时清空已填值，避免残留脏数据（表格版式下单元格保留、内容清空）
watch(
  answers,
  () => {
    for (const section of definition.value?.sections ?? []) {
      for (const item of section.items) {
        if (item.showIf && !isVisible(item) && answers.value[item.code] !== undefined) {
          delete answers.value[item.code]
        }
      }
    }
  },
  { deep: true }
)

const initAnswers = (scale: ScaleDefinition) => {
  const initial: AnswerMap = {}
  for (const section of scale.sections) {
    for (const item of section.items) {
      if (item.type === 'checkbox') initial[item.code] = []
      else if (item.type === 'matrix') initial[item.code] = {}
      else if (item.type === 'timer') initial[item.code] = 0
    }
  }
  answers.value = initial
}

const submit = () => {
  message.value = ''
  const missing: string[] = []
  for (const section of definition.value?.sections ?? []) {
    for (const item of section.items) {
      if (item.required && isVisible(item) && isEmpty(item)) missing.push(item.label || item.code)
    }
  }
  if (missing.length > 0) {
    message.value = `还有 ${missing.length} 项必填未完成：${missing.join('、')}`
    return
  }
  message.value = '本地校验通过。一期仅保存原始答案、不计分；服务端提交接口尚未接入。'
}

onMounted(async () => {
  try {
    const response = await fetch(SCALE_URL)
    if (!response.ok) throw new Error(`加载失败 HTTP ${response.status}`)
    const raw: unknown = await response.json()
    const result = validateScaleDefinition(raw)
    issues.value = result.issues
    definition.value = result.definition
    if (result.valid && result.definition) initAnswers(result.definition)
  } catch (error) {
    issues.value = [
      {
        code: 'META_LOAD_FAILED',
        path: 'scales/H2-MMSE.json',
        message: error instanceof Error ? error.message : String(error)
      }
    ]
  }
})
</script>

<style scoped>
.mmse-form { max-width: 900px; }
.text-normal { font-size: 16px; }
.text-large { font-size: 22px; }
.form-header { display: flex; justify-content: space-between; align-items: center; gap: 1rem; }
.meta { color: #868e96; font-size: 0.85rem; }
.section { margin: 1.25rem 0; }
.instruction { color: #495057; font-size: 0.9rem; }
.row { margin: 0.75rem 0; display: flex; flex-direction: column; gap: 0.35rem; }
.label { font-weight: 600; }
.required { color: #c92a2a; }
.layout-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
  margin: 1rem 0 0;
}
.layout-table + .layout-table { margin-top: -1px; }
.layout-table th,
.layout-table td {
  border: 1px solid #adb5bd;
  padding: 0.4rem 0.55rem;
  vertical-align: middle;
  text-align: left;
  font-weight: normal;
}
.layout-table .cell-text { white-space: pre-line; }
.layout-table .cell-inner { display: flex; align-items: center; gap: 0.35rem; }
.layout-table .cell-inner :deep(.options) { width: 100%; justify-content: space-around; }
.alert { border: 1px solid #f03e3e; background: #fff5f5; padding: 0.75rem 1rem; border-radius: 6px; color: #c92a2a; }
.alert-title { font-weight: 600; }
.actions { display: flex; align-items: center; gap: 1rem; margin-top: 1.5rem; }
.message { color: #2b8a3e; }
</style>
