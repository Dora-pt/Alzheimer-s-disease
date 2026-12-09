import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { validateScaleDefinition } from './index'

type Json = Record<string, unknown>

const clone = <T>(value: T): T => JSON.parse(JSON.stringify(value)) as T

const loadMmse = (): Json =>
  JSON.parse(
    readFileSync(new URL('../../../apps/shell-tauri/public/scales/H2-MMSE.json', import.meta.url), 'utf8')
  ) as Json

const minimal = (): Json => ({
  scaleCode: 'T-TEST',
  name: '测试量表',
  version: '1.0',
  status: 'active',
  category: 2,
  batch: 1,
  itemCount: 2,
  filler: 1,
  sections: [
    {
      code: 's1',
      title: '第一节',
      items: [
        { code: 'T.1', label: 'a', type: 'radio', required: true, options: [{ code: 'Y', label: '是', score: 1 }] },
        { code: 'T.2', label: 'b', type: 'radio', required: true, options: [{ code: 'Y', label: '是', score: 1 }] }
      ]
    }
  ]
})

const firstItem = (definition: Json): Json =>
  ((definition.sections as Json[])[0].items as Json[])[0]

const codes = (result: ReturnType<typeof validateScaleDefinition>): string[] =>
  result.issues.map((issue) => issue.code)

describe('H2-MMSE 正式定义', () => {
  it('通过严格校验并保留 30 个条目', () => {
    const result = validateScaleDefinition(loadMmse())
    expect(result.issues).toEqual([])
    expect(result.valid).toBe(true)
    expect(result.definition?.itemCount).toBe(30)
    expect(result.definition?.sections.length).toBe(11)
  })
})

describe('硬失败规则', () => {
  it('拒绝未知顶层字段', () => {
    const definition = loadMmse()
    definition.extra = true
    expect(codes(validateScaleDefinition(definition))).toContain('META_UNKNOWN_FIELD')
  })

  it('拒绝未知题型而不是降级为 input', () => {
    const definition = loadMmse()
    firstItem(definition).type = 'voice'
    const result = validateScaleDefinition(definition)
    expect(codes(result)).toContain('META_INVALID_TYPE')
    expect(result.valid).toBe(false)
  })

  it('itemCount 与实际条目数不一致时报错', () => {
    const definition = loadMmse()
    definition.itemCount = 29
    expect(codes(validateScaleDefinition(definition))).toContain('META_SEMANTIC_ITEM_COUNT')
  })

  it('拒绝重复条目码', () => {
    const definition = loadMmse()
    const items = ((definition.sections as Json[])[0].items as Json[])
    items[1].code = items[0].code
    expect(codes(validateScaleDefinition(definition))).toContain('META_DUPLICATE_CODE')
  })

  it('拒绝 showIf 引用不存在的条目', () => {
    const definition = loadMmse()
    firstItem(definition).showIf = "MMSE.99.9 == 'Y'"
    expect(codes(validateScaleDefinition(definition))).toContain('META_SEMANTIC_SHOWIF_REF')
  })

  it('拒绝白名单之外的插件', () => {
    const definition = loadMmse()
    firstItem(definition).plugin = 'evil'
    expect(codes(validateScaleDefinition(definition))).toContain('PLUGIN_NOT_ALLOWED')
  })

  it('matrix 条目缺少插件时硬失败', () => {
    const definition = minimal()
    firstItem(definition).type = 'matrix'
    delete firstItem(definition).options
    expect(codes(validateScaleDefinition(definition))).toContain('PLUGIN_NOT_ALLOWED')
  })

  it('公网公式引用未知条目时报错', () => {
    const definition = loadMmse()
    definition.scoring = { mode: 'formula', items: '*', formula: 'SUM + UNKNOWN.1' }
    expect(codes(validateScaleDefinition(definition))).toContain('META_SEMANTIC_FORMULA_REF')
  })
})

describe('表格版式校验', () => {
  it('章节表格漏引条目时报 ITEM_MISMATCH', () => {
    const definition = minimal()
    ;((definition.sections as Json[])[0] as Json).layout = {
      mode: 'table',
      table: {
        columns: [{ width: '50%' }, { width: '50%' }],
        rows: [{ cells: [{ text: 'a' }, { item: 'T.1' }] }]
      }
    }
    expect(codes(validateScaleDefinition(definition))).toContain('META_SEMANTIC_LAYOUT_ITEM_MISMATCH')
  })

  it('列宽合计不为 100% 时报 GRID 错误', () => {
    const definition = minimal()
    ;((definition.sections as Json[])[0] as Json).layout = {
      mode: 'table',
      table: {
        columns: [{ width: '50%' }, { width: '40%' }],
        rows: [
          { cells: [{ text: 'a' }, { item: 'T.1' }] },
          { cells: [{ text: 'b' }, { item: 'T.2' }] }
        ]
      }
    }
    expect(codes(validateScaleDefinition(definition))).toContain('META_SEMANTIC_LAYOUT_GRID')
  })
})
