import { describe, expect, it } from 'vitest'
import type { ScaleDefinition, ScaleItem } from './index'
import {
  clearHiddenAnswers,
  evaluateShowIf,
  hydrateAnswers,
  initAnswers,
  isItemVisible,
  requiredProgress,
  toResponseItems,
  validateAnswers
} from './form'

const radio = (code: string, extra: Partial<ScaleItem> = {}): ScaleItem => ({
  code,
  label: code,
  type: 'radio',
  required: true,
  options: [
    { code: '1', label: '是' },
    { code: '0', label: '否' }
  ],
  ...extra
})

const definition = (items: ScaleItem[]): ScaleDefinition => ({
  scaleCode: 'T-TEST',
  name: '测试量表',
  version: '1.0',
  status: 'active',
  category: 2,
  batch: 1,
  itemCount: items.length,
  filler: 1,
  sections: [{ code: 's1', title: '第一节', items }]
})

describe('showIf 条件显隐', () => {
  it('支持比较、逻辑与括号', () => {
    const read = (code: string) => ({ Q: '1', R: '3' })[code]
    expect(evaluateShowIf("Q == '1'", read)).toBe(true)
    expect(evaluateShowIf("Q == '0'", read)).toBe(false)
    expect(evaluateShowIf("Q == '1' && R >= 3", read)).toBe(true)
    expect(evaluateShowIf("Q == '0' && R >= 3", read)).toBe(false)
    expect(evaluateShowIf("(Q == '0' || R != '2') && Q != null", read)).toBe(true)
  })

  it('未作答与 null 判断', () => {
    const read = () => undefined
    expect(evaluateShowIf('Q == null', read)).toBe(true)
    expect(evaluateShowIf("Q != '1'", read)).toBe(true)
  })

  it('非法表达式按不显示处理', () => {
    expect(evaluateShowIf('Q == ', () => '1')).toBe(false)
    expect(evaluateShowIf("alert('x')", () => '1')).toBe(false)
  })
})

describe('条件清空与进度', () => {
  const def = definition([
    radio('A.1'),
    radio('A.2', { required: false, showIf: "A.1 == '1'" }),
    radio('A.3')
  ])

  it('上游改为否后清空子题并返回清空数', () => {
    const answers = initAnswers(def)
    answers['A.1'] = '0'
    answers['A.2'] = '0'
    expect(clearHiddenAnswers(def, answers)).toBe(1)
    expect(answers['A.2']).toBeUndefined()
    expect(isItemVisible(def.sections[0].items[1], answers)).toBe(false)
  })

  it('条件隐藏的必填题不计入应填总数', () => {
    const answers = initAnswers(def)
    answers['A.1'] = '0'
    answers['A.3'] = '1'
    const progress = requiredProgress(def, answers)
    expect(progress.requiredTotal).toBe(2)
    expect(progress.answeredTotal).toBe(2)
    expect(progress.pct).toBe(100)
  })
})

describe('校验与水合', () => {
  const def = definition([
    radio('B.1'),
    {
      code: 'B.2',
      label: '分值',
      type: 'number',
      required: true,
      min: 0,
      max: 30
    }
  ])

  it('必填缺失与数值越界给出条目级提示', () => {
    const answers = initAnswers(def)
    answers['B.2'] = 31
    const issues = validateAnswers(def, answers)
    expect(issues.map((issue) => issue.itemCode)).toEqual(['B.1', 'B.2'])
    answers['B.1'] = '1'
    answers['B.2'] = 30
    expect(validateAnswers(def, answers)).toEqual([])
  })

  it('把后端 JSON 文本值还原为表单答案并忽略未知条目与 NA', () => {
    const answers = hydrateAnswers(def, [
      { itemCode: 'B.1', value: '"1"' },
      { itemCode: 'B.2', value: '18' },
      { itemCode: 'B.404', value: '1' },
      { itemCode: 'B.1', value: null, isNa: true }
    ])
    expect(answers['B.1']).toBe('1')
    expect(answers['B.2']).toBe(18)
  })

  it('只收集可见且已填的作答，单选题带 optionCode', () => {
    const items = [
      radio('C.1'),
      radio('C.2', { showIf: "C.1 == '0'" }),
      { ...radio('C.3'), type: 'checkbox' as const, options: [{ code: 'a', label: 'a' }, { code: 'b', label: 'b' }] }
    ]
    const def2 = definition(items)
    const answers = initAnswers(def2)
    answers['C.1'] = '1'
    answers['C.2'] = '0'
    answers['C.3'] = ['a', 'b']
    expect(toResponseItems(def2, answers)).toEqual([
      { itemCode: 'C.1', value: '1', optionCode: '1' },
      { itemCode: 'C.3', value: ['a', 'b'] }
    ])
  })

  it('已落库但本次被清空/隐藏的条目补 value=null 墓碑', () => {
    const def2 = definition([radio('D.1'), radio('D.2', { showIf: "D.1 == '1'" })])
    const answers = initAnswers(def2)
    answers['D.1'] = '0'
    expect(toResponseItems(def2, answers, ['D.1', 'D.2'])).toEqual([
      { itemCode: 'D.1', value: '0', optionCode: '0' },
      { itemCode: 'D.2', value: null }
    ])
  })
})
