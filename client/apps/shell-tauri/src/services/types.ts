export type Role = 'ADMIN' | 'ASSESSOR'

export type LoginResult = {
  token: string
  username: string
  realName: string | null
  roles: string[]
  siteId: string | null
  siteCode: string | null
  siteName: string | null
}

export type RegisterPayload = {
  username: string
  password: string
  realName?: string
  siteCode: string
  registerCode: string
}

export type RegisterResult = {
  id: string
  username: string
  realName: string | null
  siteId: string
}

export type MeProfile = {
  id: string
  username: string
  realName: string | null
  roles: string[]
  siteId: string | null
  siteCode: string | null
  siteName: string | null
  lastLoginAt?: string | null
}

export type ChangePasswordPayload = {
  oldPassword: string
  newPassword: string
}

export type SiteOption = {
  siteCode: string
  siteName: string
}

export type Site = {
  id: string
  siteCode: string
  siteName: string
  registerCode: string
  status: number
}

export type SitePayload = {
  siteCode: string
  siteName: string
}

export type UnifiedMergeConflict = {
  hospitalId: string
  responseId: string
  localRevision: number
  incomingRevision: number
  reason: string
}

export type UnifiedMergeResult = {
  totalResponses: number
  inserted: number
  updated: number
  unchanged: number
  conflicts: UnifiedMergeConflict[]
  stale: UnifiedMergeConflict[]
}

export type UnifiedScaleCount = {
  scaleCode: string
  title: string
  responseCount: number
  patientCount: number
}

export type UnifiedHospitalCount = {
  hospitalId: string
  siteName: string
  responseCount: number
  patientCount: number
}

export type UnifiedStatsOverview = {
  scales: UnifiedScaleCount[]
  hospitals: UnifiedHospitalCount[]
}

export type UnifiedDistributionItem = {
  code: string
  label: string
  count: number
}

export type UnifiedFieldStats = {
  fieldCode: string
  label: string
  purpose: string
  valueType: string
  core: boolean
  answeredCount: number
  completionRate: number | null
  mean: number | null
  min: number | null
  max: number | null
  missingCount: number
  distribution: UnifiedDistributionItem[] | null
}

export type UnifiedScaleStats = {
  scaleCode: string
  title: string
  responseCount: number
  patientCount: number
  fields: UnifiedFieldStats[]
}

export type ScaleSummary = {
  scaleCode: string
  scaleName: string
  scaleVersion: string
  itemCount: number
  /** 填写形式：1受试者自评 2知情者填写 3评估者施测/评定 4混合多人 */
  filler?: number
}

export type ScaleDetail = {
  scaleCode: string
  scaleName: string
  scaleVersion: string
  definition: unknown
}

export type PageResult<T> = {
  records: T[]
  total: number
  size: number
  current: number
  pages?: number
}

export type Subject = {
  id: string
  subjectNo: string
  siteId: string
  name: string
  namePy?: string | null
  gender: number
  birthDate?: string | null
  idCardNo?: string | null
  phone?: string | null
  phone2?: string | null
  wechat?: string | null
  educationYears?: number | null
  eduLevel?: number | null
  occupation?: number | null
  workType?: number | null
  maritalStatus?: number | null
  address?: string | null
  heightCm?: number | null
  weightKg?: number | null
  caseSource?: number | null
  diagnosisCode?: number | null
  subjectStatus?: number | null
  enrollDate?: string | null
  remark?: string | null
  version?: number
  createdAt?: string
  updatedAt?: string
}

export type SubjectPayload = {
  name: string
  namePy?: string | null
  gender: number
  birthDate?: string | null
  idCardNo?: string | null
  phone?: string | null
  phone2?: string | null
  wechat?: string | null
  educationYears?: number | null
  eduLevel?: number | null
  occupation?: number | null
  workType?: number | null
  maritalStatus?: number | null
  address?: string | null
  heightCm?: number | null
  weightKg?: number | null
  caseSource?: number | null
  diagnosisCode?: number | null
  subjectStatus?: number | null
  enrollDate?: string | null
  remark?: string | null
}

export type Visit = {
  id: string
  subjectId: string
  visitType: number
  visitNo: number
  visitDate: string
  ageAtVisit?: number | null
  plannedFollowupDate?: string | null
  status?: number | null
  version?: number
  createdAt?: string
  updatedAt?: string
}

export type VisitPayload = {
  visitType: number
  visitDate: string
  ageAtVisit?: number | null
  plannedFollowupDate?: string | null
}

export type Informant = {
  informantId: string
  subjectId: string
  name?: string | null
  relationCode: string
  liveTogether?: boolean | null
  isPrimary?: boolean | null
  createdAt?: string
}

export type InformantPayload = {
  name?: string | null
  relationCode: string
  liveTogether?: boolean | null
  isPrimary?: boolean | null
}

export type Assessment = {
  id: string
  subjectId: string
  visitId: string
  scaleId: string
  scaleCode?: string | null
  scaleName?: string | null
  scaleVersion: string
  raterId?: string | null
  /** 评定评估者姓名（后端回填） */
  raterName?: string | null
  informantId?: string | null
  filledByRole?: number | null
  inviteCodeId?: string | null
  status: number
  /** 受邀量表已被评估者打回、等待原受邀者补填 */
  supplementRequired?: boolean | null
  itemDoneCount: number
  itemTotalCount: number
  version: number
  totalScore?: number | string | null
  calcStatus?: number | null
  calcDetail?: string | null
  manualScore?: number | string | null
  overrideReason?: string | null
  startedAt?: string | null
  endedAt?: string | null
  createdAt?: string
  updatedAt?: string
}

export type ItemResponse = {
  id?: string
  assessmentId?: string
  itemCode: string
  value?: string | null
  optionCode?: string | null
  isNa?: boolean | null
  naNote?: string | null
  /** 录入账号 ID；为空表示受邀者（填写者）本人填写，评估者端不可改写 */
  enteredBy?: string | null
}

export type InviteCodeInfo = {
  id: string
  code: string
  siteId?: string
  subjectId: string
  visitId: string
  informantId?: string | null
  allowedSections: string
  fillerType: number
  status: number
  expiresAt?: string | null
  usedAt?: string | null
  /** 生成邀请码的评估者姓名（后端回填） */
  createdByName?: string | null
  createdAt?: string
  updatedAt?: string
}

export type InviteAllowedScale = {
  scaleCode: string
  scaleName: string
  filler: number
}

export type InviteValidateResult = {
  subjectName: string
  subjectNoMasked: string
  allowedSections: string[]
  allowedScales?: InviteAllowedScale[]
  submittedSections?: string[]
  supplementSections?: string[]
  unavailableSections?: string[]
  fillerType: number
  expiresAt?: string | null
  valid: boolean
}

export type InviteGeneratePayload = {
  subjectId: string
  visitId: string
  informantId?: string | null
  allowedSections: string[]
  fillerType: number
  expiresAt?: string | null
}

export type InviteGenerateResult = {
  id: string
  code: string
  expiresAt?: string | null
}

export type FillEnterResult = {
  subjectName: string
  scaleDefinition: string
  assessmentId: string
  assessmentVersion: number
  responses: ItemResponse[]
  fillerType?: number
  supplementRequired?: boolean
}

export type SaveResponsesResult = {
  assessmentVersion: number
  calcStatus?: number
  totalScore?: number | string
  status?: number
}

/** TD-001 操作事件；clientEventId 由客户端生成并在离线重放时保持不变。 */
export type OperationEventPayload = {
  clientEventId: string
  eventType: string
  itemCode?: string | null
  payload?: unknown
  /** 服务端 LocalDateTime：YYYY-MM-DDTHH:mm:ss[.SSS]，不带时区后缀。 */
  occurredAt: string
}
