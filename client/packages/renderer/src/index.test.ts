import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { validateScaleDefinition } from './index'

type Json = Record<string, unknown>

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

  it('长文本沿用 text 标准题型且不允许伪造插件参数', () => {
    const definition = minimal()
    const item = firstItem(definition)
    item.type = 'text'
    delete item.options
    item.pluginConfig = { rows: 8 }
    expect(codes(validateScaleDefinition(definition))).toContain('META_INVALID_FIELD')
  })

  it('timer/card 必填参数和未知参数均硬失败', () => {
    const timer = minimal()
    const timerItem = firstItem(timer)
    timerItem.type = 'timer'
    timerItem.plugin = 'timer'
    timerItem.pluginConfig = { durationSec: 0, speech: true }
    delete timerItem.options
    const timerResult = validateScaleDefinition(timer)
    expect(codes(timerResult)).toContain('PLUGIN_CONFIG_INVALID')
    expect(codes(timerResult)).toContain('META_UNKNOWN_FIELD')

    const card = minimal()
    const cardItem = firstItem(card)
    cardItem.type = 'card'
    cardItem.plugin = 'card'
    cardItem.pluginConfig = { cardSet: '', perCardSec: 20 }
    delete cardItem.options
    expect(codes(validateScaleDefinition(card))).toContain('PLUGIN_CONFIG_INVALID')
  })
})

describe('matrix 多列表格契约', () => {
  const matrixDefinition = (): Json => {
    const definition = minimal()
    const item = firstItem(definition)
    item.type = 'matrix'
    item.plugin = 'matrix'
    item.pluginConfig = {
      rows: [
        { code: 'R1', label: '妄想' },
        { code: 'R2', label: '幻觉' }
      ],
      cols: [
        { code: 'F', label: '频率' },
        { code: 'S', label: '严重度' },
        { code: 'D', label: '痛苦度' }
      ],
      cellType: 'number',
      tableLayout: {
        headerRows: [
          [{ text: '症状', rowspan: 2 }, { text: 'NPI 评分', colspan: 3 }],
          [{ text: '频率' }, { text: '严重度' }, { text: '痛苦度' }]
        ],
        columnWidths: ['34%', '22%', '22%', '22%'],
        stickyFirstColumn: true,
        rowGroups: [{ label: '行为症状', from: 0, to: 2 }]
      }
    }
    delete item.options
    return definition
  }

  it('接受 NPI 风格多级表头、列宽、固定首列和行分组', () => {
    const result = validateScaleDefinition(matrixDefinition())
    expect(result.valid).toBe(true)
    expect(result.issues).toEqual([])
  })

  it('表头逻辑列数、列宽数量、分组交叠任一错误都硬失败', () => {
    const definition = matrixDefinition()
    const config = firstItem(definition).pluginConfig as Json
    const layout = config.tableLayout as Json
    layout.headerRows = [[{ text: '不完整表头' }]]
    layout.columnWidths = ['50%', '50%']
    layout.rowGroups = [
      { label: 'A', from: 0, to: 2 },
      { label: 'B', from: 1, to: 2 }
    ]
    const result = validateScaleDefinition(definition)
    expect(result.valid).toBe(false)
    expect(codes(result)).toContain('PLUGIN_CONFIG_INVALID')
  })

  it('拒绝重复行列编码和 tableLayout 样式键', () => {
    const definition = matrixDefinition()
    const config = firstItem(definition).pluginConfig as Json
    ;(config.rows as Json[])[1].code = 'R1'
    ;(config.tableLayout as Json).fontSize = '12px'
    const result = validateScaleDefinition(definition)
    expect(result.valid).toBe(false)
    expect(result.issues.some((issue) => issue.message.includes('code 重复'))).toBe(true)
    expect(result.issues.some((issue) => issue.path.endsWith('.fontSize'))).toBe(true)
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
