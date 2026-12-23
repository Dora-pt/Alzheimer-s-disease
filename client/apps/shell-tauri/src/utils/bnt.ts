import type { AnswerIssue, AnswerMap, ScaleDefinition, ScaleOption } from '@r4/renderer'

export const BNT_SCALE_CODE = 'H5-BNT'
export const BNT_NA = 'NA'

export function isBntScale(scaleCode?: string | null): boolean {
  return scaleCode === BNT_SCALE_CODE
}

export type BntCard = {
  no: string
  labelNo: number
  ansCode: string
  hintCode: string
  choCode: string
  namCode: string
  cueCode: string
  targetWord: string
  choOptions: ScaleOption[]
}

export type BntJudgment = 'correct' | 'cued' | 'wrong'

export type BntProgress = { requiredTotal: number; answeredTotal: number; pct: number }

type CardField = 'ANS' | 'HINT' | 'CHO' | 'NAM' | 'CUE'
type CardEntry = Partial<Record<CardField, { label: string; options?: ScaleOption[] }>>

const CARD_CODE = /^BNT\.(\d+)\.(ANS|HINT|CHO|NAM|CUE)$/
const WORD_RE = /「([^」]+)」/

export function bntCards(definition: ScaleDefinition): BntCard[] {
  const map = new Map<string, CardEntry>()
  for (const section of definition.sections) {
    for (const item of section.items) {
      const match = CARD_CODE.exec(item.code)
      if (!match) continue
      const [, no, field] = match
      const entry = map.get(no) ?? {}
      entry[field as CardField] = { label: item.label, options: item.options }
      map.set(no, entry)
    }
  }
  const cards: BntCard[] = []
  for (const [no, entry] of map) {
    const nam = entry.NAM
    if (!entry.ANS || !entry.HINT || !entry.CHO || !nam || !entry.CUE) continue
    cards.push({
      no,
      labelNo: Number(no),
      ansCode: `BNT.${no}.ANS`,
      hintCode: `BNT.${no}.HINT`,
      choCode: `BNT.${no}.CHO`,
      namCode: `BNT.${no}.NAM`,
      cueCode: `BNT.${no}.CUE`,
      targetWord: WORD_RE.exec(nam.label)?.[1] ?? '',
      choOptions: entry.CHO.options ?? []
    })
  }
  cards.sort((a, b) => a.labelNo - b.labelNo)
  return cards
}

export function bntValue(answers: AnswerMap, code: string): string {
  const raw = answers[code]
  return typeof raw === 'string' ? raw : ''
}

export function bntCardAnswered(answers: AnswerMap, card: BntCard): boolean {
  return bntValue(answers, card.ansCode).trim() !== '' || bntValue(answers, card.choCode) !== ''
}

export function bntIsNa(answers: AnswerMap, card: BntCard): boolean {
  return bntValue(answers, card.ansCode).trim() === BNT_NA
}

export function markBntNa(answers: AnswerMap, card: BntCard): AnswerMap {
  if (bntCardAnswered(answers, card)) return answers
  const next: AnswerMap = { ...answers }
  next[card.ansCode] = BNT_NA
  if (next[card.hintCode] !== 'Y') next[card.hintCode] = 'N'
  return next
}

export function bntHintOpened(answers: AnswerMap, card: BntCard): boolean {
  return bntValue(answers, card.hintCode) === 'Y' || bntValue(answers, card.choCode) !== ''
}

function progressOf(done: number, total: number): BntProgress {
  const pct = total === 0 ? 0 : Math.round((done / total) * 100)
  return { requiredTotal: total, answeredTotal: done, pct }
}

export function bntProgress(definition: ScaleDefinition, answers: AnswerMap): BntProgress {
  const cards = bntCards(definition)
  const done = cards.filter((card) => bntCardAnswered(answers, card)).length
  return progressOf(done, cards.length)
}

export function bntMissingIssues(definition: ScaleDefinition, answers: AnswerMap): AnswerIssue[] {
  return bntCards(definition)
    .filter((card) => !bntCardAnswered(answers, card))
    .map((card) => ({ itemCode: card.ansCode, message: `图卡 ${card.labelNo} 尚未作答` }))
}

export function bntJudgment(answers: AnswerMap, card: BntCard): BntJudgment | null {
  const nam = bntValue(answers, card.namCode)
  const cue = bntValue(answers, card.cueCode)
  if (nam === 'Y') return 'correct'
  if (nam === 'N' && cue === 'Y') return 'cued'
  if (nam === 'N' && cue === 'N') return 'wrong'
  return null
}

export function bntJudgeProgress(definition: ScaleDefinition, answers: AnswerMap): BntProgress {
  const cards = bntCards(definition)
  const done = cards.filter((card) => bntJudgment(answers, card) !== null).length
  return progressOf(done, cards.length)
}

export function bntJudgeIssues(definition: ScaleDefinition, answers: AnswerMap): AnswerIssue[] {
  return bntCards(definition)
    .filter((card) => bntJudgment(answers, card) === null)
    .map((card) => ({ itemCode: card.namCode, message: `图卡 ${card.labelNo} 尚未判定` }))
}

export function applyBntJudgment(
  answers: AnswerMap,
  card: BntCard,
  judgment: BntJudgment
): AnswerMap {
  const next: AnswerMap = { ...answers }
  if (judgment === 'correct') {
    next[card.namCode] = 'Y'
    delete next[card.cueCode]
  } else if (judgment === 'cued') {
    next[card.namCode] = 'N'
    next[card.cueCode] = 'Y'
  } else {
    next[card.namCode] = 'N'
    next[card.cueCode] = 'N'
  }
  return next
}
