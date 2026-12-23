import { ApiError } from '../services/api'
import type { Assessment } from '../services/types'

export const GENDER_LABELS: Record<number, string> = { 1: '男', 2: '女' }

export const EDU_LABELS: Record<number, string> = {
  1: '文盲',
  2: '小学',
  3: '初中',
  4: '高中/中专',
  5: '大专及以上'
}

export const SUBJECT_STATUS_LABELS: Record<number, string> = {
  1: '在组',
  2: '随访中',
  3: '已退出',
  4: '已完成'
}

export const VISIT_TYPE_LABELS: Record<number, string> = { 1: '基线访视', 2: '随访访视' }

export const RELATION_LABELS: Record<string, string> = {
  '1': '配偶',
  '2': '子女',
  '3': '兄弟姐妹',
  '4': '朋友',
  '5': '其他'
}

export const FILLER_TYPE_LABELS: Record<number, string> = {
  1: '受试者',
  2: '知情者',
  3: '评估者',
  4: '混合多人'
}

/** 量表填写形式（定义 filler）：1受试者自评 2知情者填写 3评估者施测/评定 4混合多人。 */
export const FILLER_ROLE_LABELS: Record<number, string> = {
  1: '受试者自评',
  2: '知情者填写',
  3: '评估者施测',
  4: '混合多人'
}

/** 实际填写者（assessment.filled_by_role）：评估者代录受试者/知情者量表时仍记 1/2。 */
export const FILLED_BY_ROLE_LABELS: Record<number, string> = {
  1: '受试者填写',
  2: '知情者填写',
  3: '评估者录入',
  4: '混合填写'
}

export const INVITE_STATUS_LABELS: Record<number, string> = {
  0: '未领取',
  1: '使用中',
  2: '已提交',
  3: '已过期',
  4: '已作废'
}

export type StatusTone = 'idle' | 'draft' | 'done' | 'locked'

/** 量表状态四态：未开始 / 草稿 / 已完成 / 已锁定。 */
export function assessmentStatus(
  assessment: Pick<Assessment, 'status' | 'itemDoneCount' | 'inviteCodeId' | 'supplementRequired'>
): {
  text: string
  tone: StatusTone
} {
  if (assessment.status === 3) return { text: '已锁定', tone: 'locked' }
  if (assessment.status === 2) return { text: '已完成', tone: 'done' }
  if (assessment.status === 1 && assessment.inviteCodeId) {
    return { text: '待评估', tone: 'draft' }
  }
  if (assessment.status === 0 && assessment.inviteCodeId && assessment.supplementRequired) {
    return { text: '待补填', tone: 'draft' }
  }
  if (assessment.status === 1 || (assessment.itemDoneCount ?? 0) > 0) {
    return { text: '草稿', tone: 'draft' }
  }
  return { text: '未开始', tone: 'idle' }
}

export function calcAge(birthDate?: string | null, at?: string | null): number | null {
  if (!birthDate) return null
  const birth = new Date(birthDate.slice(0, 10))
  if (Number.isNaN(birth.getTime())) return null
  const ref = at ? new Date(at.slice(0, 10)) : new Date()
  if (Number.isNaN(ref.getTime())) return null
  let age = ref.getFullYear() - birth.getFullYear()
  const monthDiff = ref.getMonth() - birth.getMonth()
  if (monthDiff < 0 || (monthDiff === 0 && ref.getDate() < birth.getDate())) age -= 1
  return age >= 0 && age <= 130 ? age : null
}

export function formatDate(value?: string | null): string {
  if (!value) return '—'
  return value.slice(0, 10)
}

export function formatDateTime(value?: string | null): string {
  if (!value) return '—'
  return value.slice(0, 16).replace('T', ' ')
}

export function formatClock(date: Date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

export function localToday(): string {
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
}

/** 后端 LocalDateTime 字段需要本地时间字符串 YYYY-MM-DDTHH:mm:ss。 */
export function localDateTimeAfterHours(hours: number, from: Date = new Date()): string {
  const target = new Date(from.getTime() + hours * 3600 * 1000)
  const pad = (n: number) => String(n).padStart(2, '0')
  return (
    `${target.getFullYear()}-${pad(target.getMonth() + 1)}-${pad(target.getDate())}` +
    `T${pad(target.getHours())}:${pad(target.getMinutes())}:${pad(target.getSeconds())}`
  )
}

export function formatHeightWeight(heightCm?: number | null, weightKg?: number | null): string {
  const parts: string[] = []
  if (heightCm != null) parts.push(`${heightCm} cm`)
  if (weightKg != null) parts.push(`${weightKg} kg`)
  return parts.length ? parts.join(' / ') : '—'
}

export function describeError(error: unknown, fallback = '操作失败，请稍后重试'): string {
  if (error instanceof ApiError) {
    if (error.fieldErrors.length > 0) {
      return error.fieldErrors.map((item) => item.message).join('；')
    }
    return error.message || fallback
  }
  if (error instanceof Error && error.message) return error.message
  return fallback
}
