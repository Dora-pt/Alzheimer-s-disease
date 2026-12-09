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
      <section v-for="section in definition.sections" :key="section.code" class="section">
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

          <div v-if="item.type === 'radio'" class="options">
            <label v-for="option in item.options ?? []" :key="option.code" class="option">
              <input
                type="radio"
                :name="item.code"
                :checked="answers[item.code] === option.code"
                @change="setAnswer(item.code, option.code)"
              />
              {{ option.label }}
            </label>
          </div>

          <div v-else-if="item.type === 'checkbox'" class="options">
            <label v-for="option in item.options ?? []" :key="option.code" class="option">
              <input
                type="checkbox"
                :checked="isChecked(item.code, option.code)"
                @change="toggleCheck(item.code, option.code)"
              />
              {{ option.label }}
            </label>
          </div>

          <input
            v-else-if="item.type === 'number'"
            type="number"
            :min="item.min"
            :max="item.max"
            :step="numberStep(item)"
            :value="textValue(item.code)"
            @input="onInput(item.code, $event)"
          />

          <textarea
            v-else-if="item.type === 'text'"
            :value="textValue(item.code)"
            rows="3"
            @input="onInput(item.code, $event)"
          />

          <input
            v-else-if="item.type === 'date'"
            type="date"
            :value="textValue(item.code)"
            @input="onInput(item.code, $event)"
          />

          <input
            v-else-if="item.type === 'time'"
            type="time"
            :value="textValue(item.code)"
            @input="onInput(item.code, $event)"
          />

          <table v-else-if="item.type === 'matrix'" class="matrix">
            <thead>
              <tr>
                <th />
                <th v-for="col in matrixConfig(item).cols" :key="col.code">
                  {{ col.label }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in matrixConfig(item).rows" :key="row.code">
                <th>{{ row.label }}</th>
                <td v-for="col in matrixConfig(item).cols" :key="col.code">
                  <input
                    type="text"
                    :value="matrixValue(item.code, row.code, col.code)"
                    @input="onMatrixInput(item.code, row.code, col.code, $event)"
                  />
                </td>
              </tr>
            </tbody>
          </table>

          <div v-else-if="item.type === 'timer'" class="timer-wrap">
            <Timer20s
              :duration-sec="timerDuration(item)"
              @update:model-value="setAnswer(item.code, $event)"
            />
            <span class="hint">已记录 {{ textValue(item.code) || 0 }} 秒</span>
          </div>

          <div v-else-if="item.type === 'card'" class="card-wrap">
            <CardViewer :label="item.label" />
            <textarea
              :value="textValue(item.code)"
              rows="2"
              placeholder="输入受试者作答"
              @input="onInput(item.code, $event)"
            />
          </div>
        </div>
      </section>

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
import { onMounted, ref, watch } from 'vue'
import {
  validateScaleDefinition,
  type ScaleDefinition,
  type ScaleItem,
  type ValidationIssue
} from '@r4/renderer'
import { CardViewer, FontSizeSwitch, Timer20s } from '@r4/components'

type AnswerMap = Record<string, unknown>
type MatrixRow = { code: string; label: string }
type MatrixConfig = { rows?: MatrixRow[]; cols?: MatrixRow[] }

const SCALE_URL = `${import.meta.env.BASE_URL}scales/H2-MMSE.json`

const definition = ref<ScaleDefinition | null>(null)
const issues = ref<ValidationIssue[]>([])
const answers = ref<AnswerMap>({})
const message = ref('')
const fontSize = ref<'normal' | 'large'>('normal')

const setAnswer = (code: string, value: unknown) => {
  answers.value[code] = value
}

const textValue = (code: string): string => {
  const value = answers.value[code]
  return value === undefined || value === null ? '' : String(value)
}

const onInput = (code: string, event: Event) => {
  const target = event.target as HTMLInputElement | HTMLTextAreaElement
  answers.value[code] = target.value
}

const isChecked = (code: string, optionCode: string): boolean => {
  const value = answers.value[code]
  return Array.isArray(value) && value.includes(optionCode)
}

const toggleCheck = (code: string, optionCode: string) => {
  const current = answers.value[code]
  const list = Array.isArray(current) ? [...current] : []
  const index = list.indexOf(optionCode)
  if (index >= 0) list.splice(index, 1)
  else list.push(optionCode)
  answers.value[code] = list
}

const numberStep = (item: ScaleItem): string => {
  const decimals = item.decimals ?? 0
  return decimals > 0 ? String(10 ** -decimals) : '1'
}

const matrixConfig = (item: ScaleItem): { rows: MatrixRow[]; cols: MatrixRow[] } => {
  const config = (item.pluginConfig ?? {}) as MatrixConfig
  return { rows: config.rows ?? [], cols: config.cols ?? [] }
}

const matrixValue = (code: string, rowCode: string, colCode: string): string => {
  const value = answers.value[code] as Record<string, Record<string, string>> | undefined
  return value?.[rowCode]?.[colCode] ?? ''
}

const onMatrixInput = (code: string, rowCode: string, colCode: string, event: Event) => {
  const target = event.target as HTMLInputElement
  const current = (answers.value[code] as Record<string, Record<string, string>> | undefined) ?? {}
  const row = current[rowCode] ?? {}
  row[colCode] = target.value
  current[rowCode] = row
  answers.value[code] = current
}

const timerDuration = (item: ScaleItem): number => {
  const config = (item.pluginConfig ?? {}) as { durationSec?: number }
  return config.durationSec ?? 20
}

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

// VR-04：条件不成立时清空已填值，避免残留脏数据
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
      if (item.required && isVisible(item) && isEmpty(item)) missing.push(item.label)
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
.options { display: flex; gap: 1rem; flex-wrap: wrap; }
.option { display: inline-flex; gap: 0.25rem; align-items: center; }
.matrix { border-collapse: collapse; }
.matrix th, .matrix td { border: 1px solid #dee2e6; padding: 0.25rem 0.5rem; }
.matrix input { width: 4rem; }
.timer-wrap, .card-wrap { display: flex; flex-direction: column; gap: 0.5rem; }
.hint { color: #868e96; font-size: 0.85rem; }
.alert { border: 1px solid #f03e3e; background: #fff5f5; padding: 0.75rem 1rem; border-radius: 6px; color: #c92a2a; }
.alert-title { font-weight: 600; }
.actions { display: flex; align-items: center; gap: 1rem; margin-top: 1.5rem; }
.message { color: #2b8a3e; }
</style>
