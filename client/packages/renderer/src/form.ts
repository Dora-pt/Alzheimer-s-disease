// 通用表单逻辑：条件显隐（showIf）、作答初始化/水合/收集、必填与范围校验。
// 不含任何量表专属逻辑，P-03 录入页与 P-07 填写页共用同一套实现。

import type { ScaleDefinition, ScaleItem } from './index'

export type AnswerMap = Record<string, unknown>

export type ResponsePayload = {
  itemCode: string
  value: unknown
  optionCode?: string
  isNa?: boolean
  naNote?: string
}

export type StoredResponse = {
  itemCode: string
  value?: unknown
  isNa?: boolean | null
}

export type AnswerIssue = {
  itemCode: string
  message: string
}

export function collectItems(definition: ScaleDefinition): ScaleItem[] {
  const items: ScaleItem[] = []
  for (const section of definition.sections) {
    for (const item of section.items) items.push(item)
  }
  return items
}

// ---------- showIf 受控求值：只支持 <条目 运算符 值> 与 && || () ----------

type Token = { kind: 'id' | 'op' | 'lit' | 'paren' | 'logic'; text: string }

const TOKEN_RE =
  /\s*(&&|\|\||==|!=|<=|>=|[()<>]=?|'(?:[^'\\]|\\.)*'|"(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?|[A-Za-z_][A-Za-z0-9_.]*)/g

function tokenize(expr: string): Token[] {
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
    else if (raw === 'null') tokens.push({ kind: 'lit', text: 'null' })
    else tokens.push({ kind: 'id', text: raw })
  }
  if (expr.slice(lastIndex).trim() !== '') throw new Error('showIf 含未识别片段')
  return tokens
}

function answerToString(value: unknown): string | null {
  if (value === undefined || value === null || value === '') return null
  if (Array.isArray(value)) return value.join(',')
  return String(value)
}

function compare(left: string | null, op: string, literal: string): boolean {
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

type AnswerReader = (itemCode: string) => unknown

export function evaluateShowIf(expr: string, readAnswer: AnswerReader): boolean {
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
      return compare(answerToString(readAnswer(code)), op.text, literal.text)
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

export function isItemVisible(item: ScaleItem, answers: AnswerMap): boolean {
  if (!item.showIf) return true
  return evaluateShowIf(item.showIf, (code) => answers[code])
}

export function isEmptyAnswer(item: ScaleItem, value: unknown): boolean {
  if (item.type === 'checkbox') return !Array.isArray(value) || value.length === 0
  if (item.type === 'matrix') {
    if (!value || typeof value !== 'object') return true
    return Object.values(value as Record<string, Record<string, string>>).every((row) =>
      Object.values(row ?? {}).every((cell) => !cell)
    )
  }
  if (item.type === 'timer') return typeof value !== 'number' || value <= 0
  return value === undefined || value === null || String(value).trim() === ''
}

export function initAnswers(definition: ScaleDefinition): AnswerMap {
  const initial: AnswerMap = {}
  for (const section of definition.sections) {
    for (const item of section.items) {
      if (item.type === 'checkbox') initial[item.code] = []
      else if (item.type === 'matrix') initial[item.code] = {}
      else if (item.type === 'timer') initial[item.code] = 0
    }
  }
  return initial
}

/** VR-04：条件不成立时清空已填值，返回本次清空的条目数。 */
export function clearHiddenAnswers(definition: ScaleDefinition, answers: AnswerMap): number {
  let cleared = 0
  for (const section of definition.sections) {
    for (const item of section.items) {
      if (item.showIf && !isItemVisible(item, answers) && answers[item.code] !== undefined) {
        delete answers[item.code]
        cleared += 1
      }
    }
  }
  return cleared
}

export function requiredProgress(
  definition: ScaleDefinition,
  answers: AnswerMap
): { requiredTotal: number; answeredTotal: number; pct: number } {
  let requiredTotal = 0
  let answeredTotal = 0
  for (const section of definition.sections) {
    for (const item of section.items) {
      if (!item.required || !isItemVisible(item, answers)) continue
      requiredTotal += 1
      if (!isEmptyAnswer(item, answers[item.code])) answeredTotal += 1
    }
  }
  const pct = requiredTotal === 0 ? 0 : Math.round((answeredTotal / requiredTotal) * 100)
  return { requiredTotal, answeredTotal, pct }
}

export function validateAnswers(definition: ScaleDefinition, answers: AnswerMap): AnswerIssue[] {
  const issues: AnswerIssue[] = []
  for (const section of definition.sections) {
    for (const item of section.items) {
      if (!isItemVisible(item, answers)) continue
      const value = answers[item.code]
      const empty = isEmptyAnswer(item, value)
      const label = item.label || item.code
      if (item.required && empty) {
        issues.push({ itemCode: item.code, message: `「${label}」为必填项` })
        continue
      }
      if (empty) continue
      if (item.type === 'number') {
        const num = Number(value)
        if (Number.isNaN(num)) {
          issues.push({ itemCode: item.code, message: `「${label}」需填写数字` })
          continue
        }
        const hasRange = item.min !== undefined || item.max !== undefined
        if (hasRange && (item.min === undefined || num >= item.min) && (item.max === undefined || num <= item.max)) {
          continue
        }
        if (hasRange) {
          const range = `${item.min ?? '-∞'}–${item.max ?? '+∞'}`
          issues.push({ itemCode: item.code, message: `「${label}」应在 ${range} 之间` })
        }
      }
    }
  }
  return issues
}

function parseStoredValue(raw: unknown): unknown {
  if (raw === undefined || raw === null) return undefined
  if (typeof raw !== 'string') return raw
  try {
    return JSON.parse(raw)
  } catch {
    return raw
  }
}

function coerceAnswer(item: ScaleItem, value: unknown): unknown {
  switch (item.type) {
    case 'radio':
      return typeof value === 'string' ? value : String(value)
    case 'checkbox': {
      if (Array.isArray(value)) return value.map((entry) => String(entry))
      return typeof value === 'string' && value !== '' ? [value] : []
    }
    case 'number': {
      const num = typeof value === 'number' ? value : Number(value)
      return Number.isNaN(num) ? '' : num
    }
    case 'matrix':
      return value && typeof value === 'object' && !Array.isArray(value) ? value : {}
    case 'timer': {
      const num = Number(value)
      return Number.isNaN(num) ? 0 : num
    }
    default:
      return typeof value === 'string' ? value : String(value)
  }
}

/** 把后端返回的作答行（value 为 JSON 文本）还原为表单 answers。 */
export function hydrateAnswers(definition: ScaleDefinition, responses: StoredResponse[]): AnswerMap {
  const answers = initAnswers(definition)
  const items = new Map(collectItems(definition).map((item) => [item.code, item]))
  for (const response of responses) {
    if (response.isNa) continue
    const item = items.get(response.itemCode)
    if (!item) continue
    const parsed = parseStoredValue(response.value)
    if (parsed === undefined) continue
    answers[item.code] = coerceAnswer(item, parsed)
  }
  return answers
}

/**
 * 收集当前可见且已填写的作答，供 PUT .../responses 提交。
 * previouslySaved 为上次已落库的条目码：本次已清空/隐藏的条目补 value=null 墓碑，
 * 让服务端删除旧作答（VR-04 不残留脏数据）。
 */
export function toResponseItems(
  definition: ScaleDefinition,
  answers: AnswerMap,
  previouslySaved?: Iterable<string>
): ResponsePayload[] {
  const payloads: ResponsePayload[] = []
  for (const section of definition.sections) {
    for (const item of section.items) {
      if (!isItemVisible(item, answers)) continue
      const value = answers[item.code]
      if (isEmptyAnswer(item, value)) continue
      const base = { itemCode: item.code }
      if (item.type === 'radio') {
        const text = String(value)
        payloads.push({ ...base, value: text, optionCode: text })
      } else if (item.type === 'checkbox') {
        payloads.push({ ...base, value: (value as unknown[]).map((entry) => String(entry)) })
      } else if (item.type === 'number') {
        const num = Number(value)
        payloads.push({ ...base, value: Number.isNaN(num) ? value : num })
      } else {
        payloads.push({ ...base, value })
      }
    }
  }
  if (previouslySaved) {
    const present = new Set(payloads.map((payload) => payload.itemCode))
    for (const code of previouslySaved) {
      if (!present.has(code)) payloads.push({ itemCode: code, value: null })
    }
  }
  return payloads
}
