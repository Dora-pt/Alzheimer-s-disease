// 量表元数据严格校验器（对齐《量表元数据规范 v1.8》）
// 未知字段 / 未知题型 / 未知插件 / 重复编码 / 错误引用 => 硬失败，不降级。

export type ItemType =
  | 'radio'
  | 'checkbox'
  | 'number'
  | 'text'
  | 'date'
  | 'time'
  | 'matrix'
  | 'timer'
  | 'card'

export type ScaleOption = {
  code: string
  label: string
  score?: number
}

export type MatrixAxisItem = {
  code: string
  label: string
}

export type MatrixHeaderCell = {
  text: string
  colspan?: number
  rowspan?: number
}

export type MatrixRowGroup = {
  label: string
  from: number
  to: number
}

export type MatrixTableLayout = {
  headerRows?: MatrixHeaderCell[][]
  columnWidths?: string[]
  stickyFirstColumn?: boolean
  rowGroups?: MatrixRowGroup[]
}

export type MatrixPluginConfig = {
  rows: MatrixAxisItem[]
  cols: MatrixAxisItem[]
  cellType: 'radio' | 'checkbox' | 'number' | 'text'
  tableLayout?: MatrixTableLayout
}

export type ScaleItem = {
  code: string
  label: string
  type: ItemType
  required: boolean
  options?: ScaleOption[]
  unit?: string
  min?: number
  max?: number
  decimals?: number
  allowNA?: boolean
  showIf?: string
  scoring?: Record<string, unknown>
  validation?: { rule: string; message?: string }
  plugin?: string
  pluginConfig?: Record<string, unknown>
}

export type TableCell = {
  text?: string
  item?: string
  colspan?: number
  rowspan?: number
}

export type TableRow = { cells: TableCell[] }

export type TableLayout = {
  headerRows?: TableCell[][]
  columns?: { width: string }[]
  rows: TableRow[]
}

export type SectionLayout = {
  mode?: 'table'
  table?: TableLayout
} | null

export type ScaleSection = {
  code: string
  title: string
  instruction?: string
  layout?: SectionLayout
  items: ScaleItem[]
}

export type NormDefinition =
  | { type: 'education'; education: string; threshold: number }
  | { type: 'range'; from: number; to: number; label: string }

export type ScoringMode = 'sum' | 'reverse' | 'formula' | 'rule' | 'none'

export type ScoringDefinition = {
  mode: ScoringMode
  items?: '*' | string[]
  reverseItems?: string[]
  formula?: string
  description?: string
  norms?: NormDefinition[]
}

export type ScaleDefinition = {
  scaleCode: string
  name: string
  version: string | number
  status: 'active' | 'inactive'
  category: number
  batch: 1 | 2
  itemCount: number
  scoreRange?: { min: number; max: number }
  filler: 1 | 2 | 3 | 4
  scoring?: ScoringDefinition
  sections: ScaleSection[]
}

export type ValidationIssue = {
  code: string
  path: string
  message: string
}

export type ValidationResult = {
  valid: boolean
  definition: ScaleDefinition | null
  issues: ValidationIssue[]
}

const ITEM_CODE_RE = /^[A-Z][A-Z0-9]*(\.[A-Z0-9]+)+$/
const SCALE_CODE_RE = /^[A-Z][A-Z0-9]*(-[A-Z0-9]+)*$/
const ITEM_TYPES: ItemType[] = [
  'radio',
  'checkbox',
  'number',
  'text',
  'date',
  'time',
  'matrix',
  'timer',
  'card'
]
const PLUGIN_TYPES: ItemType[] = ['matrix', 'timer', 'card']
const SCORING_MODES: ScoringMode[] = ['sum', 'reverse', 'formula', 'rule', 'none']

const SCALE_KEYS = [
  'scaleCode',
  'name',
  'version',
  'status',
  'category',
  'batch',
  'itemCount',
  'scoreRange',
  'filler',
  'scoring',
  'sections'
]
const SECTION_KEYS = ['code', 'title', 'instruction', 'layout', 'items']
const ITEM_KEYS = [
  'code',
  'label',
  'type',
  'required',
  'options',
  'unit',
  'min',
  'max',
  'decimals',
  'allowNA',
  'showIf',
  'scoring',
  'validation',
  'plugin',
  'pluginConfig'
]
const OPTION_KEYS = ['code', 'label', 'score']
const SCORING_KEYS = ['mode', 'items', 'reverseItems', 'formula', 'description', 'norms']
const LAYOUT_KEYS = ['mode', 'table']
const TABLE_KEYS = ['headerRows', 'columns', 'rows']
const CELL_KEYS = ['text', 'item', 'colspan', 'rowspan']
const STYLE_KEYS = [
  'font',
  'fontSize',
  'color',
  'background',
  'backgroundColor',
  'border',
  'borderWidth',
  'margin',
  'padding',
  'lineHeight',
  'style',
  'css',
  'className'
]

type Obj = Record<string, unknown>

function isObject(value: unknown): value is Obj {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function checkUnknownKeys(obj: Obj, allowed: string[], path: string, issues: ValidationIssue[]) {
  for (const key of Object.keys(obj)) {
    if (!allowed.includes(key)) {
      issues.push({
        code: 'META_UNKNOWN_FIELD',
        path: `${path}.${key}`,
        message: `未知字段 ${key}`
      })
    }
  }
}

function isNonEmptyString(value: unknown): value is string {
  return typeof value === 'string' && value.trim().length > 0
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}

function collectItemCodes(sections: ScaleSection[]): Set<string> {
  const codes = new Set<string>()
  for (const section of sections) {
    for (const item of section.items) codes.add(item.code)
  }
  return codes
}

function validateOption(option: unknown, index: number, path: string, issues: ValidationIssue[]): ScaleOption | null {
  const optionPath = `${path}[${index}]`
  if (!isObject(option)) {
    issues.push({ code: 'META_INVALID_FIELD', path: optionPath, message: '选项必须是对象' })
    return null
  }
  checkUnknownKeys(option, OPTION_KEYS, optionPath, issues)
  if (!isNonEmptyString(option.code)) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: `${optionPath}.code`, message: '选项缺少 code' })
  }
  if (!isNonEmptyString(option.label)) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: `${optionPath}.label`, message: '选项缺少 label' })
  }
  if (option.score !== undefined && !isFiniteNumber(option.score)) {
    issues.push({ code: 'META_INVALID_FIELD', path: `${optionPath}.score`, message: '选项 score 必须是数字' })
  }
  return {
    code: (option.code as string) ?? '',
    label: (option.label as string) ?? '',
    ...(option.score !== undefined ? { score: option.score as number } : {})
  }
}

function validateShowIf(expr: string, path: string, itemCodes: Set<string>, issues: ValidationIssue[]) {
  if (/eval|function|=>|<script|javascript:/i.test(expr)) {
    issues.push({ code: 'META_SEMANTIC_SHOWIF_SYNTAX', path, message: 'showIf 含可执行内容' })
    return
  }
  const withoutStrings = expr.replace(/'[^']*'/g, "''").replace(/"[^"]*"/g, '""')
  if (!/^[A-Za-z0-9_.\s<>=!&|()'"]*$/.test(withoutStrings)) {
    issues.push({ code: 'META_SEMANTIC_SHOWIF_SYNTAX', path, message: 'showIf 含非法字符' })
    return
  }
  const identifiers = withoutStrings.match(/[A-Z][A-Z0-9]*(?:\.[A-Z0-9]+)*/g) ?? []
  for (const id of identifiers) {
    if (id === 'null' || id === 'true' || id === 'false') continue
    if (!itemCodes.has(id)) {
      issues.push({
        code: 'META_SEMANTIC_SHOWIF_REF',
        path,
        message: `showIf 引用了不存在的条目 ${id}`
      })
    }
  }
  if (/(^|[^&])&([^&]|$)/.test(withoutStrings) || /(^|[^|])\|([^|]|$)/.test(withoutStrings)) {
    issues.push({ code: 'META_SEMANTIC_SHOWIF_SYNTAX', path, message: 'showIf 逻辑运算符必须写成 && 或 ||' })
  }
}

function validateFormula(formula: string, path: string, itemCodes: Set<string>, issues: ValidationIssue[]) {
  if (/'|"|=>|eval|function|<script/i.test(formula)) {
    issues.push({ code: 'META_SEMANTIC_FORMULA_SYNTAX', path, message: '公式含字符串或可执行内容' })
    return
  }
  const stripped = formula.replace(/\bround\b/g, '').replace(/\bSUM\b/g, '')
  if (!/^[A-Za-z0-9_.+\-*/()\s]*$/.test(stripped)) {
    issues.push({ code: 'META_SEMANTIC_FORMULA_SYNTAX', path, message: '公式含非法字符' })
    return
  }
  const identifiers = stripped.match(/[A-Z][A-Z0-9]*(?:\.[A-Z0-9]+)*/g) ?? []
  for (const id of identifiers) {
    if (!itemCodes.has(id)) {
      issues.push({
        code: 'META_SEMANTIC_FORMULA_REF',
        path,
        message: `公式引用了不存在的条目 ${id}`
      })
    }
  }
  const parens = [...formula].filter((ch) => ch === '(' || ch === ')')
  let depth = 0
  for (const ch of parens) {
    depth += ch === '(' ? 1 : -1
    if (depth < 0) break
  }
  if (depth !== 0) {
    issues.push({ code: 'META_SEMANTIC_FORMULA_SYNTAX', path, message: '公式括号不匹配' })
  }
  if (/[+\-*/]\s*$/.test(formula.trim())) {
    issues.push({ code: 'META_SEMANTIC_FORMULA_SYNTAX', path, message: '公式不能以运算符结尾' })
  }
}

function validateNorms(norms: unknown, path: string, issues: ValidationIssue[]): NormDefinition[] {
  if (!Array.isArray(norms)) {
    issues.push({ code: 'META_INVALID_FIELD', path, message: 'norms 必须是数组' })
    return []
  }
  const result: NormDefinition[] = []
  let shape: string | null = null
  const educationSeen = new Set<string>()
  const ranges: { from: number; to: number }[] = []
  norms.forEach((norm, index) => {
    const normPath = `${path}[${index}]`
    if (!isObject(norm)) {
      issues.push({ code: 'META_INVALID_FIELD', path: normPath, message: 'norms 条目必须是对象' })
      return
    }
    const type = norm.type
    if (type !== 'education' && type !== 'range') {
      issues.push({ code: 'META_INVALID_FIELD', path: `${normPath}.type`, message: 'norms.type 只能为 education 或 range' })
      return
    }
    if (shape === null) shape = type
    else if (shape !== type) {
      issues.push({ code: 'META_SEMANTIC_NORMS_MIXED', path: normPath, message: '同一 norms 数组只能使用一种形态' })
    }
    if (type === 'education') {
      checkUnknownKeys(norm, ['type', 'education', 'threshold'], normPath, issues)
      if (!isNonEmptyString(norm.education)) {
        issues.push({ code: 'META_REQUIRED_FIELD', path: `${normPath}.education`, message: '缺少 education' })
      } else if (educationSeen.has(norm.education)) {
        issues.push({ code: 'META_SEMANTIC_NORMS_DUPLICATE', path: `${normPath}.education`, message: `教育分档重复：${norm.education}` })
      } else {
        educationSeen.add(norm.education)
      }
      if (!isFiniteNumber(norm.threshold)) {
        issues.push({ code: 'META_REQUIRED_FIELD', path: `${normPath}.threshold`, message: 'threshold 必须是数字' })
      }
      result.push({
        type: 'education',
        education: (norm.education as string) ?? '',
        threshold: (norm.threshold as number) ?? 0
      })
    } else {
      checkUnknownKeys(norm, ['type', 'from', 'to', 'label'], normPath, issues)
      if (!isFiniteNumber(norm.from) || !isFiniteNumber(norm.to)) {
        issues.push({ code: 'META_REQUIRED_FIELD', path: normPath, message: 'range 的 from/to 必须是数字' })
      }
      if (!isNonEmptyString(norm.label)) {
        issues.push({ code: 'META_REQUIRED_FIELD', path: `${normPath}.label`, message: '缺少 label' })
      }
      if (isFiniteNumber(norm.from) && isFiniteNumber(norm.to)) {
        if (norm.from > norm.to) {
          issues.push({ code: 'META_SEMANTIC_NORMS_RANGE', path: normPath, message: 'range 的 from 不能大于 to' })
        }
        for (const existing of ranges) {
          if (norm.from <= existing.to && existing.from <= norm.to) {
            issues.push({ code: 'META_SEMANTIC_NORMS_RANGE', path: normPath, message: 'range 区间重叠' })
            break
          }
        }
        ranges.push({ from: norm.from, to: norm.to })
      }
      result.push({
        type: 'range',
        from: (norm.from as number) ?? 0,
        to: (norm.to as number) ?? 0,
        label: (norm.label as string) ?? ''
      })
    }
  })
  return result
}

function validateScoring(
  scoring: unknown,
  path: string,
  sections: ScaleSection[],
  issues: ValidationIssue[]
): ScoringDefinition | undefined {
  if (!isObject(scoring)) {
    issues.push({ code: 'META_INVALID_FIELD', path, message: 'scoring 必须是对象' })
    return undefined
  }
  checkUnknownKeys(scoring, SCORING_KEYS, path, issues)
  const mode = scoring.mode
  if (!SCORING_MODES.includes(mode as ScoringMode)) {
    issues.push({
      code: 'META_INVALID_ENUM',
      path: `${path}.mode`,
      message: 'scoring.mode 只能是 sum/reverse/formula/rule/none'
    })
    return undefined
  }
  const itemCodes = collectItemCodes(sections)
  let items: '*' | string[] | undefined

  if (mode !== 'none' && mode !== 'rule') {
    if (scoring.items === undefined) {
      issues.push({ code: 'META_REQUIRED_FIELD', path: `${path}.items`, message: 'sum/reverse/formula 必须给 items' })
    }
  }
  if (scoring.items !== undefined) {
    if (scoring.items === '*') {
      items = '*'
    } else if (Array.isArray(scoring.items)) {
      const list = scoring.items as unknown[]
      if (list.length === 0) {
        issues.push({ code: 'META_INVALID_FIELD', path: `${path}.items`, message: 'items 数组不能为空' })
      }
      const seen = new Set<string>()
      for (const code of list) {
        if (!isNonEmptyString(code)) {
          issues.push({ code: 'META_INVALID_FIELD', path: `${path}.items`, message: 'items 只能包含条目码字符串' })
          continue
        }
        if (!itemCodes.has(code)) {
          issues.push({ code: 'META_SEMANTIC_SCORING_REF', path: `${path}.items`, message: `items 引用了不存在的条目 ${code}` })
        }
        if (seen.has(code)) {
          issues.push({ code: 'META_SEMANTIC_SCORING_DUPLICATE', path: `${path}.items`, message: `items 重复：${code}` })
        }
        seen.add(code)
      }
      items = [...seen]
    } else {
      issues.push({ code: 'META_INVALID_FIELD', path: `${path}.items`, message: 'items 必须是 "*" 或数组' })
    }
  }

  if (mode === 'reverse') {
    if (!Array.isArray(scoring.reverseItems) || scoring.reverseItems.length === 0) {
      issues.push({ code: 'META_REQUIRED_FIELD', path: `${path}.reverseItems`, message: 'reverse 模式必须给 reverseItems' })
    } else {
      for (const code of scoring.reverseItems) {
        if (!isNonEmptyString(code) || !itemCodes.has(code)) {
          issues.push({ code: 'META_SEMANTIC_SCORING_REF', path: `${path}.reverseItems`, message: `reverseItems 引用了不存在的条目 ${String(code)}` })
        } else if (Array.isArray(items) && !items.includes(code)) {
          issues.push({ code: 'META_SEMANTIC_SCORING_SUBSET', path: `${path}.reverseItems`, message: `${code} 不在 items 内` })
        }
      }
    }
  }

  if (mode === 'formula') {
    if (!isNonEmptyString(scoring.formula)) {
      issues.push({ code: 'META_REQUIRED_FIELD', path: `${path}.formula`, message: 'formula 模式必须给 formula' })
    } else {
      validateFormula(scoring.formula, `${path}.formula`, itemCodes, issues)
    }
  }

  if (scoring.norms !== undefined) {
    validateNorms(scoring.norms, `${path}.norms`, issues)
  }

  return {
    mode: mode as ScoringMode,
    ...(items !== undefined ? { items } : {}),
    ...(Array.isArray(scoring.reverseItems) ? { reverseItems: scoring.reverseItems as string[] } : {}),
    ...(typeof scoring.formula === 'string' ? { formula: scoring.formula } : {}),
    ...(typeof scoring.description === 'string' ? { description: scoring.description } : {}),
    ...(scoring.norms !== undefined ? { norms: validateNorms(scoring.norms, `${path}.norms`, []) } : {})
  }
}

function validatePluginConfig(
  plugin: string,
  config: unknown,
  path: string,
  issues: ValidationIssue[]
): Record<string, unknown> | undefined {
  if (!isObject(config)) {
    issues.push({ code: 'PLUGIN_CONFIG_INVALID', path, message: `${plugin} 缺少 pluginConfig` })
    return undefined
  }
  if (plugin === 'matrix') {
    checkUnknownKeys(config, ['rows', 'cols', 'cellType', 'tableLayout'], path, issues)
    const rows = config.rows
    const cols = config.cols
    if (!Array.isArray(rows) || rows.length === 0) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.rows`, message: 'matrix.rows 必须是非空数组' })
    }
    if (!Array.isArray(cols) || cols.length === 0) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.cols`, message: 'matrix.cols 必须是非空数组' })
    }
    const validateAxis = (value: unknown, axisPath: string) => {
      if (!Array.isArray(value)) return
      const seen = new Set<string>()
      value.forEach((entry, index) => {
        const entryPath = `${axisPath}[${index}]`
        if (!isObject(entry)) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: entryPath, message: 'matrix 行列项必须是对象' })
          return
        }
        checkUnknownKeys(entry, ['code', 'label'], entryPath, issues)
        if (!isNonEmptyString(entry.code)) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${entryPath}.code`, message: 'matrix 行列项 code 必填' })
        } else if (seen.has(entry.code)) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${entryPath}.code`, message: `matrix 行列项 code 重复 ${entry.code}` })
        } else {
          seen.add(entry.code)
        }
        if (!isNonEmptyString(entry.label)) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${entryPath}.label`, message: 'matrix 行列项 label 必填' })
        }
      })
    }
    validateAxis(rows, `${path}.rows`)
    validateAxis(cols, `${path}.cols`)

    if (!['radio', 'checkbox', 'number', 'text'].includes(config.cellType as string)) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.cellType`, message: 'matrix.cellType 必填且只能为 radio/checkbox/number/text' })
    }

    if (config.tableLayout !== undefined) {
      validateMatrixTableLayout(config.tableLayout, `${path}.tableLayout`, Array.isArray(rows) ? rows.length : 0, Array.isArray(cols) ? cols.length : 0, issues)
    }
  } else if (plugin === 'timer') {
    checkUnknownKeys(config, ['durationSec', 'recordHints'], path, issues)
    if (!isFiniteNumber(config.durationSec) || config.durationSec <= 0) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.durationSec`, message: 'timer.durationSec 必须是正数' })
    }
    if (config.recordHints !== undefined && typeof config.recordHints !== 'boolean') {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.recordHints`, message: 'recordHints 必须是布尔值' })
    }
  } else if (plugin === 'card') {
    checkUnknownKeys(config, ['cardSet', 'perCardSec', 'recordHints'], path, issues)
    if (!isNonEmptyString(config.cardSet)) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.cardSet`, message: 'card.cardSet 必填' })
    }
    if (!isFiniteNumber(config.perCardSec) || config.perCardSec <= 0) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.perCardSec`, message: 'card.perCardSec 必须是正数' })
    }
    if (config.recordHints !== undefined && typeof config.recordHints !== 'boolean') {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.recordHints`, message: 'recordHints 必须是布尔值' })
    }
  } else {
    issues.push({ code: 'PLUGIN_NOT_ALLOWED', path, message: `插件 ${plugin} 不在白名单` })
  }
  return config
}

function validateMatrixTableLayout(
  raw: unknown,
  path: string,
  rowCount: number,
  colCount: number,
  issues: ValidationIssue[]
) {
  if (!isObject(raw)) {
    issues.push({ code: 'PLUGIN_CONFIG_INVALID', path, message: 'matrix.tableLayout 必须是对象' })
    return
  }
  checkUnknownKeys(raw, ['headerRows', 'columnWidths', 'stickyFirstColumn', 'rowGroups'], path, issues)
  for (const styleKey of STYLE_KEYS) {
    if (styleKey in raw) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.${styleKey}`, message: 'matrix.tableLayout 禁止样式键' })
    }
  }

  const logicalCols = 1 + colCount
  if (raw.headerRows !== undefined) {
    if (!Array.isArray(raw.headerRows) || raw.headerRows.length === 0) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.headerRows`, message: 'headerRows 必须是非空数组' })
    } else {
      const occupancy: boolean[][] = []
      const ensureRow = (index: number) => {
        if (!occupancy[index]) occupancy[index] = []
      }
      raw.headerRows.forEach((row, rowIndex) => {
        const rowPath = `${path}.headerRows[${rowIndex}]`
        ensureRow(rowIndex)
        if (!Array.isArray(row) || row.length === 0) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: rowPath, message: 'matrix 表头行必须是非空数组' })
          return
        }
        let col = 0
        row.forEach((cell, cellIndex) => {
          const cellPath = `${rowPath}[${cellIndex}]`
          while (occupancy[rowIndex][col]) col += 1
          if (!isObject(cell)) {
            issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: cellPath, message: 'matrix 表头格必须是对象' })
            col += 1
            return
          }
          checkUnknownKeys(cell, ['text', 'colspan', 'rowspan'], cellPath, issues)
          for (const styleKey of STYLE_KEYS) {
            if (styleKey in cell) {
              issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${cellPath}.${styleKey}`, message: 'matrix 表头格禁止样式键' })
            }
          }
          if (!isNonEmptyString(cell.text)) {
            issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${cellPath}.text`, message: 'matrix 表头格 text 必填' })
          }
          const spans = ['colspan', 'rowspan'] as const
          for (const spanKey of spans) {
            const span = cell[spanKey]
            if (span !== undefined && (!Number.isInteger(span) || (span as number) < 1 || (span as number) > 10)) {
              issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${cellPath}.${spanKey}`, message: `${spanKey} 取值必须为 1–10` })
            }
          }
          const colspan = Number.isInteger(cell.colspan) ? (cell.colspan as number) : 1
          const rowspan = Number.isInteger(cell.rowspan) ? (cell.rowspan as number) : 1
          for (let r = 0; r < rowspan; r += 1) {
            ensureRow(rowIndex + r)
            for (let c = 0; c < colspan; c += 1) {
              if (occupancy[rowIndex + r][col + c]) {
                issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: cellPath, message: 'matrix 表头格交叠' })
              }
              occupancy[rowIndex + r][col + c] = true
            }
          }
          col += colspan
        })
      })
      occupancy.forEach((row, rowIndex) => {
        const width = row.filter(Boolean).length
        if (width !== logicalCols) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.headerRows[${rowIndex}]`, message: `matrix 表头展开宽度 ${width} 与逻辑列数 ${logicalCols} 不符` })
        }
      })
    }
  }

  if (raw.columnWidths !== undefined) {
    if (!Array.isArray(raw.columnWidths) || raw.columnWidths.length !== logicalCols) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.columnWidths`, message: `columnWidths 长度必须为 ${logicalCols}` })
    } else {
      let sum = 0
      raw.columnWidths.forEach((width, index) => {
        if (typeof width !== 'string' || !/^\d+(\.\d+)?%$/.test(width)) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.columnWidths[${index}]`, message: '列宽必须是百分比字符串' })
        } else {
          sum += parseFloat(width)
        }
      })
      if (Math.abs(sum - 100) > 0.1) {
        issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.columnWidths`, message: `列宽合计应为 100%，当前 ${sum}%` })
      }
    }
  }

  if (raw.stickyFirstColumn !== undefined && typeof raw.stickyFirstColumn !== 'boolean') {
    issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.stickyFirstColumn`, message: 'stickyFirstColumn 必须是布尔值' })
  }

  if (raw.rowGroups !== undefined) {
    if (!Array.isArray(raw.rowGroups)) {
      issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${path}.rowGroups`, message: 'rowGroups 必须是数组' })
    } else {
      const intervals: Array<{ from: number; to: number; path: string }> = []
      raw.rowGroups.forEach((group, index) => {
        const groupPath = `${path}.rowGroups[${index}]`
        if (!isObject(group)) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: groupPath, message: 'rowGroup 必须是对象' })
          return
        }
        checkUnknownKeys(group, ['label', 'from', 'to'], groupPath, issues)
        if (!isNonEmptyString(group.label)) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${groupPath}.label`, message: 'rowGroup.label 必填' })
        }
        const from = group.from
        const to = group.to
        if (!Number.isInteger(from) || !Number.isInteger(to) || (from as number) < 0 || (from as number) >= (to as number) || (to as number) > rowCount) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: groupPath, message: `rowGroup 范围须满足 0 ≤ from < to ≤ ${rowCount}` })
          return
        }
        intervals.push({ from: from as number, to: to as number, path: groupPath })
      })
      intervals.sort((a, b) => a.from - b.from)
      for (let index = 1; index < intervals.length; index += 1) {
        if (intervals[index].from < intervals[index - 1].to) {
          issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: intervals[index].path, message: 'rowGroups 区间不得交叠' })
        }
      }
    }
  }
}

function validateCell(
  cell: unknown,
  cellPath: string,
  isHeader: boolean,
  itemCodes: Set<string>,
  issues: ValidationIssue[]
): TableCell | null {
  if (!isObject(cell)) {
    issues.push({ code: 'META_INVALID_FIELD', path: cellPath, message: '单元格必须是对象' })
    return null
  }
  checkUnknownKeys(cell, CELL_KEYS, cellPath, issues)
  for (const styleKey of STYLE_KEYS) {
    if (styleKey in cell) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_STYLE', path: `${cellPath}.${styleKey}`, message: '版式禁止样式键' })
    }
  }
  if (isHeader && 'item' in cell) {
    issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: cellPath, message: '表头单元格不得引用条目' })
  }
  if (!isHeader) {
    const hasText = 'text' in cell
    const hasItem = 'item' in cell
    if (hasText && hasItem) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: cellPath, message: '单元格不能同时是文本和控件' })
    } else if (!hasText && !hasItem) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: cellPath, message: '单元格必须有 text 或 item' })
    }
  }
  for (const spanKey of ['colspan', 'rowspan'] as const) {
    if (cell[spanKey] !== undefined) {
      const span = cell[spanKey]
      if (!Number.isInteger(span) || (span as number) < 1 || (span as number) > 10) {
        issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${cellPath}.${spanKey}`, message: `${spanKey} 取值必须为 1–10` })
      }
    }
  }
  if (!isHeader && 'item' in cell) {
    if (!isNonEmptyString(cell.item)) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_ITEM_MISMATCH', path: `${cellPath}.item`, message: 'item 必须是非空条目码' })
    } else if (!itemCodes.has(cell.item)) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_ITEM_MISMATCH', path: `${cellPath}.item`, message: `引用了未知条目 ${cell.item}` })
    }
    if (cell.rowspan !== undefined) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${cellPath}.rowspan`, message: '控件格不得跨行' })
    }
  }
  return cell
}

function validateTableLayout(
  table: unknown,
  path: string,
  section: ScaleSection,
  issues: ValidationIssue[]
) {
  if (!isObject(table)) {
    issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path, message: 'table 必须是对象' })
    return
  }
  checkUnknownKeys(table, TABLE_KEYS, path, issues)
  const itemCodes = new Set(section.items.map((item) => item.code))
  const referenced = new Map<string, number>()

  const trackItem = (code: string) => {
    referenced.set(code, (referenced.get(code) ?? 0) + 1)
  }

  const headerRows = table.headerRows
  let logicalCols = 0
  if (headerRows !== undefined) {
    if (!Array.isArray(headerRows)) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${path}.headerRows`, message: 'headerRows 必须是数组' })
    } else {
      headerRows.forEach((row, rowIndex) => {
        if (!Array.isArray(row)) {
          issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${path}.headerRows[${rowIndex}]`, message: '表头行必须是单元格数组' })
          return
        }
        for (const [cellIndex, cell] of row.entries()) {
          if (isObject(cell) && 'item' in cell) {
            issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${path}.headerRows[${rowIndex}][${cellIndex}]`, message: '表头单元格不得引用条目' })
          }
          validateCell(cell, `${path}.headerRows[${rowIndex}][${cellIndex}]`, true, itemCodes, issues)
        }
      })
    }
  }

  const columns = table.columns
  if (columns !== undefined) {
    if (!Array.isArray(columns)) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${path}.columns`, message: 'columns 必须是数组' })
    } else {
      logicalCols = columns.length
      let widthSum = 0
      columns.forEach((col, index) => {
        const colPath = `${path}.columns[${index}]`
        if (!isObject(col)) {
          issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: colPath, message: '列定义必须是对象' })
          return
        }
        checkUnknownKeys(col, ['width'], colPath, issues)
        if (!isNonEmptyString(col.width) || !/^\d+(\.\d+)?%$/.test(col.width)) {
          issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${colPath}.width`, message: '列宽必须是百分比字符串' })
        } else {
          widthSum += parseFloat(col.width)
        }
      })
      if (Math.abs(widthSum - 100) > 0.1) {
        issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${path}.columns`, message: `列宽合计应为 100%，当前 ${widthSum}%` })
      }
    }
  }

  const rows = table.rows
  if (!Array.isArray(rows) || rows.length === 0) {
    issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${path}.rows`, message: 'rows 必须是非空数组' })
    return
  }

  const occupancy: boolean[][] = []
  const ensureRow = (index: number) => {
    if (!occupancy[index]) occupancy[index] = []
  }
  let maxWidth = 0

  rows.forEach((row, rowIndex) => {
    const rowPath = `${path}.rows[${rowIndex}]`
    if (!isObject(row)) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: rowPath, message: '数据行必须是对象' })
      return
    }
    checkUnknownKeys(row, ['cells'], rowPath, issues)
    if (!Array.isArray(row.cells) || row.cells.length === 0) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${rowPath}.cells`, message: 'cells 必须是非空数组' })
      return
    }
    ensureRow(rowIndex)
    let col = 0
    for (const [cellIndex, rawCell] of (row.cells as unknown[]).entries()) {
      const cell = validateCell(rawCell, `${rowPath}.cells[${cellIndex}]`, false, itemCodes, issues)
      const colspan = isObject(cell) && Number.isInteger(cell.colspan) ? Math.max(1, cell.colspan as number) : 1
      const rowspan = isObject(cell) && Number.isInteger(cell.rowspan) ? (cell.rowspan as number) : 1
      while (occupancy[rowIndex][col]) col += 1
      for (let r = 0; r < rowspan; r += 1) {
        ensureRow(rowIndex + r)
        for (let c = 0; c < colspan; c += 1) {
          if (occupancy[rowIndex + r][col + c]) {
            issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${rowPath}.cells[${cellIndex}]`, message: '单元格交叠' })
          }
          occupancy[rowIndex + r][col + c] = true
        }
      }
      if (isObject(cell) && typeof cell.item === 'string') {
        trackItem(cell.item)
      }
      col += colspan
      maxWidth = Math.max(maxWidth, col)
    }
  })

  // 矩形网格：每行展开后占满同一列数
  for (let r = 0; r < occupancy.length; r += 1) {
    const width = occupancy[r].filter((v) => v).length
    if (logicalCols > 0 && width !== logicalCols) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${path}.rows[${r}]`, message: `第 ${r + 1} 行宽度 ${width} 与列数 ${logicalCols} 不符` })
    } else if (logicalCols === 0 && width !== maxWidth) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${path}.rows[${r}]`, message: `第 ${r + 1} 行宽度 ${width} 与最大列数 ${maxWidth} 不符` })
    }
  }

  // 条目恰好一次
  for (const item of section.items) {
    const count = referenced.get(item.code) ?? 0
    if (count !== 1) {
      issues.push({
        code: 'META_SEMANTIC_LAYOUT_ITEM_MISMATCH',
        path: `${path}.rows`,
        message: `条目 ${item.code} 在表格中出现 ${count} 次（应恰好 1 次）`
      })
    }
  }
  for (const code of referenced.keys()) {
    if (!itemCodes.has(code)) {
      issues.push({ code: 'META_SEMANTIC_LAYOUT_ITEM_MISMATCH', path: `${path}.rows`, message: `表格引用了本节外的条目 ${code}` })
    }
  }
}

function validateItem(
  raw: unknown,
  index: number,
  path: string,
  itemCodes: Set<string>,
  issues: ValidationIssue[]
): ScaleItem | null {
  const itemPath = `${path}[${index}]`
  if (!isObject(raw)) {
    issues.push({ code: 'META_INVALID_FIELD', path: itemPath, message: '条目必须是对象' })
    return null
  }
  checkUnknownKeys(raw, ITEM_KEYS, itemPath, issues)

  if (!isNonEmptyString(raw.code)) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: `${itemPath}.code`, message: '条目缺少 code' })
  } else if (!ITEM_CODE_RE.test(raw.code)) {
    issues.push({ code: 'META_INVALID_CODE', path: `${itemPath}.code`, message: `条目码 ${raw.code} 不符合 ^[A-Z][A-Z0-9]*(\\.[A-Z0-9]+)+$` })
  }
  if (!isNonEmptyString(raw.label)) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: `${itemPath}.label`, message: '条目缺少 label' })
  }
  const type = raw.type
  const validType = ITEM_TYPES.includes(type as ItemType)
  if (!validType) {
    issues.push({ code: 'META_INVALID_TYPE', path: `${itemPath}.type`, message: `未知题型 ${String(type)}` })
  }
  if (typeof raw.required !== 'boolean') {
    issues.push({ code: 'META_REQUIRED_FIELD', path: `${itemPath}.required`, message: 'required 必须是布尔值' })
  }

  let options: ScaleOption[] | undefined
  if (type === 'radio' || type === 'checkbox') {
    if (!Array.isArray(raw.options) || raw.options.length === 0) {
      issues.push({ code: 'META_REQUIRED_FIELD', path: `${itemPath}.options`, message: `${String(type)} 必须提供 options` })
    } else {
      const seen = new Set<string>()
      const validated: ScaleOption[] = []
      raw.options.forEach((option, optionIndex) => {
        const parsed = validateOption(option, optionIndex, `${itemPath}.options`, issues)
        if (!parsed) return
        if (seen.has(parsed.code)) {
          issues.push({ code: 'META_DUPLICATE_CODE', path: `${itemPath}.options[${optionIndex}].code`, message: `选项码重复 ${parsed.code}` })
        }
        seen.add(parsed.code)
        validated.push(parsed)
      })
      options = validated
    }
  } else if (raw.options !== undefined) {
    issues.push({ code: 'META_INVALID_FIELD', path: `${itemPath}.options`, message: `${String(type)} 不允许 options` })
  }

  for (const numericKey of ['min', 'max'] as const) {
    if (raw[numericKey] !== undefined && !isFiniteNumber(raw[numericKey])) {
      issues.push({ code: 'META_INVALID_FIELD', path: `${itemPath}.${numericKey}`, message: `${numericKey} 必须是数字` })
    }
  }
  if (isFiniteNumber(raw.min) && isFiniteNumber(raw.max) && raw.min > raw.max) {
    issues.push({ code: 'META_SEMANTIC_ITEM_RANGE', path: itemPath, message: 'min 不能大于 max' })
  }
  if (raw.decimals !== undefined && (!Number.isInteger(raw.decimals) || (raw.decimals as number) < 0)) {
    issues.push({ code: 'META_INVALID_FIELD', path: `${itemPath}.decimals`, message: 'decimals 必须是非负整数' })
  }
  if (options !== undefined && (raw.decimals !== undefined || raw.min !== undefined || raw.max !== undefined || raw.unit !== undefined)) {
    issues.push({ code: 'META_INVALID_FIELD', path: itemPath, message: 'radio/checkbox 不允许 unit/min/max/decimals' })
  }

  if (raw.showIf !== undefined) {
    if (!isNonEmptyString(raw.showIf)) {
      issues.push({ code: 'META_INVALID_FIELD', path: `${itemPath}.showIf`, message: 'showIf 必须是非空字符串' })
    } else {
      validateShowIf(raw.showIf, `${itemPath}.showIf`, itemCodes, issues)
    }
  }

  if (raw.validation !== undefined) {
    if (!isObject(raw.validation)) {
      issues.push({ code: 'META_INVALID_FIELD', path: `${itemPath}.validation`, message: 'validation 必须是对象' })
    } else {
      checkUnknownKeys(raw.validation, ['rule', 'message'], `${itemPath}.validation`, issues)
      if (!isNonEmptyString(raw.validation.rule)) {
        issues.push({ code: 'META_REQUIRED_FIELD', path: `${itemPath}.validation.rule`, message: 'validation.rule 必填' })
      }
    }
  }

  let plugin: string | undefined
  if (raw.plugin !== undefined && raw.plugin !== null) {
    if (!isNonEmptyString(raw.plugin)) {
      issues.push({ code: 'PLUGIN_NOT_ALLOWED', path: `${itemPath}.plugin`, message: 'plugin 必须是非空字符串' })
    } else {
      plugin = raw.plugin
      if (!['matrix', 'timer', 'card'].includes(plugin)) {
        issues.push({ code: 'PLUGIN_NOT_ALLOWED', path: `${itemPath}.plugin`, message: `插件 ${plugin} 不在白名单` })
      }
      if (validType && PLUGIN_TYPES.includes(type as ItemType) && plugin !== type) {
        issues.push({ code: 'PLUGIN_CONFIG_INVALID', path: `${itemPath}.plugin`, message: `${String(type)} 条目必须使用同名插件` })
      }
    }
  } else if (validType && PLUGIN_TYPES.includes(type as ItemType)) {
    issues.push({ code: 'PLUGIN_NOT_ALLOWED', path: `${itemPath}.plugin`, message: `${String(type)} 条目必须指定插件` })
  }

  let pluginConfig: Record<string, unknown> | undefined
  if (raw.pluginConfig !== undefined) {
    if (plugin === undefined) {
      issues.push({ code: 'META_INVALID_FIELD', path: `${itemPath}.pluginConfig`, message: '无 plugin 时禁止出现 pluginConfig' })
    } else {
      pluginConfig = validatePluginConfig(plugin, raw.pluginConfig, `${itemPath}.pluginConfig`, issues)
    }
  }

  return {
    code: (raw.code as string) ?? '',
    label: (raw.label as string) ?? '',
    type: type as ItemType,
    required: raw.required === true,
    ...(options !== undefined ? { options } : {}),
    ...(typeof raw.unit === 'string' ? { unit: raw.unit } : {}),
    ...(isFiniteNumber(raw.min) ? { min: raw.min } : {}),
    ...(isFiniteNumber(raw.max) ? { max: raw.max } : {}),
    ...(Number.isInteger(raw.decimals) ? { decimals: raw.decimals as number } : {}),
    ...(typeof raw.allowNA === 'boolean' ? { allowNA: raw.allowNA } : {}),
    ...(typeof raw.showIf === 'string' ? { showIf: raw.showIf } : {}),
    ...(isObject(raw.scoring) ? { scoring: raw.scoring } : {}),
    ...(isObject(raw.validation) ? { validation: raw.validation as { rule: string; message?: string } } : {}),
    ...(plugin !== undefined ? { plugin } : {}),
    ...(pluginConfig !== undefined ? { pluginConfig } : {})
  }
}

export function validateScaleDefinition(raw: unknown): ValidationResult {
  const issues: ValidationIssue[] = []
  const empty: ValidationResult = { valid: false, definition: null, issues }

  if (!isObject(raw)) {
    issues.push({ code: 'META_INVALID_ROOT', path: '$', message: '元数据根必须是对象' })
    return empty
  }
  checkUnknownKeys(raw, SCALE_KEYS, '$', issues)

  if (!isNonEmptyString(raw.scaleCode)) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: '$.scaleCode', message: '缺少 scaleCode' })
  } else if (!SCALE_CODE_RE.test(raw.scaleCode)) {
    issues.push({ code: 'META_INVALID_CODE', path: '$.scaleCode', message: 'scaleCode 不符合 ^[A-Z][A-Z0-9]*(-[A-Z0-9]+)*$' })
  }
  if (!isNonEmptyString(raw.name)) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: '$.name', message: '缺少 name' })
  }
  if (!(isNonEmptyString(raw.version) || isFiniteNumber(raw.version))) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: '$.version', message: '缺少 version' })
  }
  if (raw.status !== 'active' && raw.status !== 'inactive') {
    issues.push({ code: 'META_INVALID_ENUM', path: '$.status', message: 'status 只能是 active/inactive' })
  }
  if (!Number.isInteger(raw.category) || (raw.category as number) < 1 || (raw.category as number) > 7) {
    issues.push({ code: 'META_INVALID_ENUM', path: '$.category', message: 'category 取值 1–7' })
  }
  if (raw.batch !== 1 && raw.batch !== 2) {
    issues.push({ code: 'META_INVALID_ENUM', path: '$.batch', message: 'batch 只能是 1 或 2' })
  }
  if (!Number.isInteger(raw.itemCount) || (raw.itemCount as number) < 0) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: '$.itemCount', message: 'itemCount 必须是非负整数' })
  }
  if (![1, 2, 3, 4].includes(raw.filler as number)) {
    issues.push({ code: 'META_INVALID_ENUM', path: '$.filler', message: 'filler 取值 1–4' })
  }
  if (raw.scoreRange !== undefined) {
    if (!isObject(raw.scoreRange)) {
      issues.push({ code: 'META_INVALID_FIELD', path: '$.scoreRange', message: 'scoreRange 必须是对象' })
    } else {
      checkUnknownKeys(raw.scoreRange, ['min', 'max'], '$.scoreRange', issues)
      if (!isFiniteNumber(raw.scoreRange.min) || !isFiniteNumber(raw.scoreRange.max)) {
        issues.push({ code: 'META_INVALID_FIELD', path: '$.scoreRange', message: 'scoreRange.min/max 必须是数字' })
      } else if (raw.scoreRange.min > raw.scoreRange.max) {
        issues.push({ code: 'META_SEMANTIC_ITEM_RANGE', path: '$.scoreRange', message: 'scoreRange.min 不能大于 max' })
      }
    }
  }

  if (!Array.isArray(raw.sections) || raw.sections.length === 0) {
    issues.push({ code: 'META_REQUIRED_FIELD', path: '$.sections', message: 'sections 必须是非空数组' })
    return empty
  }

  // 第一遍：收集条目码，供 showIf / scoring / layout 引用校验
  const collectedCodes = new Set<string>()
  ;(raw.sections as unknown[]).forEach((section) => {
    if (isObject(section) && Array.isArray(section.items)) {
      for (const item of section.items) {
        if (isObject(item) && typeof item.code === 'string') collectedCodes.add(item.code)
      }
    }
  })

  const sections: ScaleSection[] = []
  const sectionCodes = new Set<string>()
  let totalItems = 0

  ;(raw.sections as unknown[]).forEach((rawSection, sectionIndex) => {
    const sectionPath = `$.sections[${sectionIndex}]`
    if (!isObject(rawSection)) {
      issues.push({ code: 'META_INVALID_FIELD', path: sectionPath, message: '分节必须是对象' })
      return
    }
    checkUnknownKeys(rawSection, SECTION_KEYS, sectionPath, issues)
    if (!isNonEmptyString(rawSection.code)) {
      issues.push({ code: 'META_REQUIRED_FIELD', path: `${sectionPath}.code`, message: '分节缺少 code' })
    } else if (sectionCodes.has(rawSection.code)) {
      issues.push({ code: 'META_DUPLICATE_CODE', path: `${sectionPath}.code`, message: `分节码重复 ${rawSection.code}` })
    } else {
      sectionCodes.add(rawSection.code)
    }
    if (!isNonEmptyString(rawSection.title)) {
      issues.push({ code: 'META_REQUIRED_FIELD', path: `${sectionPath}.title`, message: '分节缺少 title' })
    }

    const items: ScaleItem[] = []
    if (!Array.isArray(rawSection.items) || rawSection.items.length === 0) {
      issues.push({ code: 'META_REQUIRED_FIELD', path: `${sectionPath}.items`, message: '分节 items 必须是非空数组' })
    } else {
      const localCodes = new Set<string>()
      rawSection.items.forEach((rawItem, itemIndex) => {
        const parsed = validateItem(rawItem, itemIndex, `${sectionPath}.items`, collectedCodes, issues)
        if (!parsed) return
        if (parsed.code) {
          if (localCodes.has(parsed.code) || collectedCodes.has(parsed.code)) {
            // collectedCodes 含全部；用出现次数区分重复
          }
          localCodes.add(parsed.code)
        }
        items.push(parsed)
      })
      // 条目码全局唯一
      const counts = new Map<string, number>()
      for (const item of items) counts.set(item.code, (counts.get(item.code) ?? 0) + 1)
      for (const [code, count] of counts) {
        if (count > 1) {
          issues.push({ code: 'META_DUPLICATE_CODE', path: `${sectionPath}.items`, message: `条目码在分节内重复 ${code}` })
        }
      }
      totalItems += items.length
    }

    let layout: SectionLayout | undefined
    if (rawSection.layout !== undefined && rawSection.layout !== null) {
      const layoutPath = `${sectionPath}.layout`
      if (!isObject(rawSection.layout)) {
        issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: layoutPath, message: 'layout 必须是对象' })
      } else {
        checkUnknownKeys(rawSection.layout, LAYOUT_KEYS, layoutPath, issues)
        if (rawSection.layout.mode !== undefined && rawSection.layout.mode !== 'table') {
          issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: `${layoutPath}.mode`, message: 'layout.mode 只能为 table' })
        }
        if (rawSection.layout.table !== undefined) {
          const sectionForLayout: ScaleSection = {
            code: (rawSection.code as string) ?? '',
            title: (rawSection.title as string) ?? '',
            items
          }
          validateTableLayout(rawSection.layout.table, `${layoutPath}.table`, sectionForLayout, issues)
        } else if (rawSection.layout.mode === 'table') {
          issues.push({ code: 'META_SEMANTIC_LAYOUT_GRID', path: layoutPath, message: 'mode=table 时必须给 table' })
        }
        layout = { mode: 'table', ...(isObject(rawSection.layout.table) ? { table: rawSection.layout.table as TableLayout } : {}) }
      }
    }

    sections.push({
      code: (rawSection.code as string) ?? '',
      title: (rawSection.title as string) ?? '',
      ...(typeof rawSection.instruction === 'string' ? { instruction: rawSection.instruction } : {}),
      ...(layout !== undefined ? { layout } : {}),
      items
    })
  })

  // 全局条目码唯一性
  const globalCounts = new Map<string, number>()
  for (const section of sections) {
    for (const item of section.items) {
      globalCounts.set(item.code, (globalCounts.get(item.code) ?? 0) + 1)
    }
  }
  for (const [code, count] of globalCounts) {
    if (count > 1) {
      issues.push({ code: 'META_DUPLICATE_CODE', path: '$.sections', message: `条目码全局重复 ${code}` })
    }
  }

  if (Number.isInteger(raw.itemCount) && raw.itemCount !== totalItems) {
    issues.push({
      code: 'META_SEMANTIC_ITEM_COUNT',
      path: '$.itemCount',
      message: `itemCount=${String(raw.itemCount)} 与实际条目数 ${totalItems} 不一致`
    })
  }

  const scoring = raw.scoring !== undefined
    ? validateScoring(raw.scoring, '$.scoring', sections, issues)
    : undefined

  const definition: ScaleDefinition = {
    scaleCode: (raw.scaleCode as string) ?? '',
    name: (raw.name as string) ?? '',
    version: (raw.version as string | number) ?? '',
    status: raw.status as 'active' | 'inactive',
    category: raw.category as number,
    batch: raw.batch as 1 | 2,
    itemCount: raw.itemCount as number,
    ...(isObject(raw.scoreRange)
      ? { scoreRange: { min: raw.scoreRange.min as number, max: raw.scoreRange.max as number } }
      : {}),
    filler: raw.filler as 1 | 2 | 3 | 4,
    ...(scoring !== undefined ? { scoring } : {}),
    sections
  }

  return { valid: issues.length === 0, definition, issues }
}

export function parseScaleDefinition(raw: unknown): ValidationResult {
  return validateScaleDefinition(raw)
}

export {
  collectItems,
  evaluateShowIf,
  isItemVisible,
  isEmptyAnswer,
  initAnswers,
  clearHiddenAnswers,
  requiredProgress,
  validateAnswers,
  hydrateAnswers,
  toResponseItems
} from './form'
export type {
  AnswerMap,
  ResponsePayload,
  StoredResponse,
  AnswerIssue
} from './form'
