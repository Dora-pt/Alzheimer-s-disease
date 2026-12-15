<template>
  <div class="mmse-page">
    <header class="page-head">
      <div>
        <p class="eyebrow">量表评估 · {{ definition?.scaleCode ?? 'MMSE' }}</p>
        <h2>{{ definition?.name ?? '简明精神状态检查' }}</h2>
        <div class="chip-row">
          <span class="chip">版本 {{ definition?.version ?? '—' }}</span>
          <span class="chip">{{ requiredTotal }} 项必填</span>
          <span class="chip chip-muted">一期仅保存原始答案，不计分</span>
        </div>
      </div>
      <div class="head-actions">
        <span class="font-label">字号</span>
        <FontSizeSwitch v-model="fontSize" />
      </div>
    </header>

    <div v-if="issues.length" class="alert">
      <p class="alert-title">
        元数据校验未通过，已阻止渲染
      </p>
      <p v-for="issue in issues" :key="`${issue.code}-${issue.path}`" class="alert-line">
        [{{ issue.code }}] {{ issue.path }}：{{ issue.message }}
      </p>
    </div>

    <article
      v-if="definition && !issues.length"
      class="paper"
      :class="fontSize === 'large' ? 'text-large' : 'text-normal'"
    >
      <header class="paper-head">
        <div>
          <p class="paper-kicker">H2 · MMSE</p>
          <h3 class="paper-title">{{ definition.name }}</h3>
          <p class="paper-sub">mini-mental state examination, MMSE</p>
        </div>
        <div class="paper-meta">
          <span class="paper-code">{{ definition.scaleCode }}</span>
          <span>v{{ definition.version }}</span>
          <span>{{ itemTotal }} 项</span>
        </div>
      </header>

      <MetadataTableForm
        v-model="answers"
        :definition="definition"
        :is-item-visible="isVisible"
      >
        <template #control="{ item, value, update }">
          <ItemControl
            :item="item"
            :model-value="value"
            @update:model-value="update"
          />
        </template>
      </MetadataTableForm>

      <footer class="paper-foot">
        <div class="progress-block">
          <div class="progress-text">
            <span>完成进度</span>
            <strong>{{ answeredTotal }} / {{ requiredTotal }}</strong>
          </div>
          <div class="progress-track" role="progressbar" :aria-valuenow="progressPct" aria-valuemin="0" aria-valuemax="100">
            <i class="progress-fill" :style="{ width: `${progressPct}%` }" />
          </div>
        </div>

        <div class="foot-actions">
          <span v-if="message" class="message" :class="{ 'is-error': !messageOk }">{{ message }}</span>
          <button type="button" class="btn btn-primary" @click="submit">
            提交量表
          </button>
        </div>
      </footer>
    </article>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  validateScaleDefinition,
  type ScaleDefinition,
  type ScaleItem,
  type ValidationIssue
} from '@r4/renderer'
import { FontSizeSwitch, MetadataTableForm } from '@r4/components'
import ItemControl from '../components/ItemControl.vue'

type AnswerMap = Record<string, unknown>

const SCALE_URL = `${import.meta.env.BASE_URL}scales/H2-MMSE.json`

const definition = ref<ScaleDefinition | null>(null)
const issues = ref<ValidationIssue[]>([])
const answers = ref<AnswerMap>({})
const message = ref('')
const messageOk = ref(true)
const fontSize = ref<'normal' | 'large'>('normal')

const itemsByCode = computed(() => {
  const map = new Map<string, ScaleItem>()
  for (const section of definition.value?.sections ?? []) {
    for (const item of section.items) map.set(item.code, item)
  }
  return map
})

const itemTotal = computed(() => itemsByCode.value.size)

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

const requiredTotal = computed(() => {
  let total = 0
  for (const section of definition.value?.sections ?? []) {
    for (const item of section.items) {
      if (item.required && isVisible(item)) total += 1
    }
  }
  return total
})

const answeredTotal = computed(() => {
  let total = 0
  for (const section of definition.value?.sections ?? []) {
    for (const item of section.items) {
      if (item.required && isVisible(item) && !isEmpty(item)) total += 1
    }
  }
  return total
})

const progressPct = computed(() =>
  requiredTotal.value === 0 ? 0 : Math.round((answeredTotal.value / requiredTotal.value) * 100)
)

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
  messageOk.value = true
  const missing: string[] = []
  for (const section of definition.value?.sections ?? []) {
    for (const item of section.items) {
      if (item.required && isVisible(item) && isEmpty(item)) missing.push(item.label || item.code)
    }
  }
  if (missing.length > 0) {
    const preview = missing.slice(0, 3).join('、')
    const suffix = missing.length > 3 ? ' 等' : ''
    messageOk.value = false
    message.value = `还有 ${missing.length} 项必填未完成：${preview}${suffix}`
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
.mmse-page {
  display: flex;
  flex-direction: column;
}

.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.font-label {
  color: var(--ink-400);
  font-size: 12px;
}

/* ---------- 纸质表单 ---------- */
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

/* ---------- 页脚 ---------- */
.paper-foot {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  flex-wrap: wrap;
  margin-top: 24px;
  padding-top: 18px;
  border-top: 1px solid var(--line);
}

.progress-block {
  flex: 1;
  min-width: 220px;
  max-width: 320px;
}

.progress-text {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 7px;
  color: var(--ink-500);
  font-size: 12px;
}

.progress-text strong {
  color: var(--brand-800);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.progress-track {
  height: 6px;
  border-radius: 99px;
  background: #e8edeb;
  overflow: hidden;
}

.progress-fill {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, var(--brand-600), var(--brand-500));
  transition: width 0.25s ease;
}

.foot-actions {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.message {
  color: var(--success);
  font-size: 13px;
  max-width: 460px;
}

.message.is-error {
  color: var(--danger);
}

/* ---------- 元数据告警 ---------- */
.alert {
  max-width: 1000px;
  padding: 14px 18px;
  border: 1px solid #f3c2bd;
  border-left: 4px solid var(--danger);
  border-radius: 10px;
  background: var(--danger-bg);
  color: #8f1d14;
  font-size: 13px;
}

.alert-title {
  font-weight: 700;
}

.alert-line {
  margin-top: 6px;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12px;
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
