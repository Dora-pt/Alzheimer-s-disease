import type { ResponsePayload } from '@r4/renderer'
import { apiRequest, apiRequestBlob } from './api'
import type {
  Assessment,
  FillEnterResult,
  Informant,
  InformantPayload,
  InviteCodeInfo,
  InviteGeneratePayload,
  InviteGenerateResult,
  InviteValidateResult,
  ItemResponse,
  LoginResult,
  OperationEventPayload,
  PageResult,
  RegisterPayload,
  RegisterResult,
  SaveResponsesResult,
  ScaleDetail,
  ScaleSummary,
  Subject,
  SubjectPayload,
  Visit,
  VisitPayload
} from './types'

const enc = encodeURIComponent

export const authApi = {
  register: (payload: RegisterPayload) =>
    apiRequest<RegisterResult>('/api/v1/auth/register', {
      method: 'POST',
      body: payload,
      auth: false
    }),
  login: (username: string, password: string) =>
    apiRequest<LoginResult>('/api/v1/auth/login', {
      method: 'POST',
      body: { username, password },
      auth: false
    })
}

export const scaleApi = {
  list: () => apiRequest<ScaleSummary[]>('/api/v1/scales'),
  get: (scaleCode: string, version?: string) =>
    apiRequest<ScaleDetail>(
      `/api/v1/scales/${enc(scaleCode)}${version ? `?version=${enc(version)}` : ''}`
    )
}

export const subjectApi = {
  list: (params: { page?: number; size?: number; keyword?: string } = {}) => {
    const query = new URLSearchParams()
    query.set('page', String(params.page ?? 1))
    query.set('size', String(params.size ?? 10))
    if (params.keyword && params.keyword.trim()) query.set('keyword', params.keyword.trim())
    return apiRequest<PageResult<Subject>>(`/api/v1/subjects?${query.toString()}`)
  },
  get: (id: string) => apiRequest<Subject>(`/api/v1/subjects/${enc(id)}`),
  create: (payload: SubjectPayload) =>
    apiRequest<Subject>('/api/v1/subjects', { method: 'POST', body: payload })
}

export const visitApi = {
  list: (subjectId: string) => apiRequest<Visit[]>(`/api/v1/subjects/${enc(subjectId)}/visits`),
  create: (subjectId: string, payload: VisitPayload) =>
    apiRequest<Visit>(`/api/v1/subjects/${enc(subjectId)}/visits`, {
      method: 'POST',
      body: payload
    }),
  get: (id: string) => apiRequest<Visit>(`/api/v1/visits/${enc(id)}`),
  lock: (id: string) => apiRequest<Visit>(`/api/v1/visits/${enc(id)}/lock`, { method: 'POST' })
}

export const informantApi = {
  list: (subjectId: string) =>
    apiRequest<Informant[]>(`/api/v1/subjects/${enc(subjectId)}/informants`),
  create: (subjectId: string, payload: InformantPayload) =>
    apiRequest<Informant>(`/api/v1/subjects/${enc(subjectId)}/informants`, {
      method: 'POST',
      body: payload
    })
}

export const assessmentApi = {
  list: (visitId: string) =>
    apiRequest<Assessment[]>(`/api/v1/visits/${enc(visitId)}/assessments`),
  create: (visitId: string, payload: { scaleCode: string; scaleVersion?: string }) =>
    apiRequest<Assessment>(`/api/v1/visits/${enc(visitId)}/assessments`, {
      method: 'POST',
      body: payload
    }),
  get: (id: string) => apiRequest<Assessment>(`/api/v1/assessments/${enc(id)}`),
  responses: (id: string) => apiRequest<ItemResponse[]>(`/api/v1/assessments/${enc(id)}/responses`),
  saveResponses: (id: string, assessmentVersion: number, responses: ResponsePayload[]) =>
    apiRequest<SaveResponsesResult>(`/api/v1/assessments/${enc(id)}/responses`, {
      method: 'PUT',
      body: { assessmentVersion, responses }
    }),
  submit: (id: string, assessmentVersion: number) =>
    apiRequest<SaveResponsesResult>(`/api/v1/assessments/${enc(id)}/submit`, {
      method: 'POST',
      body: { assessmentVersion }
    }),
  returnForSupplement: (id: string, assessmentVersion: number) =>
    apiRequest<SaveResponsesResult>(`/api/v1/assessments/${enc(id)}/return-for-supplement`, {
      method: 'POST',
      body: { assessmentVersion }
    }),
  events: (id: string, events: OperationEventPayload[]) =>
    apiRequest<void>(`/api/v1/assessments/${enc(id)}/events`, {
      method: 'POST',
      body: events
    })
}

export const inviteApi = {
  validate: (code: string) =>
    apiRequest<InviteValidateResult>('/api/v1/invite-codes/validate', {
      method: 'POST',
      body: { code },
      auth: false
    }),
  generate: (payload: InviteGeneratePayload) =>
    apiRequest<InviteGenerateResult>('/api/v1/invite-codes', { method: 'POST', body: payload }),
  list: (subjectId?: string) =>
    apiRequest<InviteCodeInfo[]>(
      `/api/v1/invite-codes${subjectId ? `?subjectId=${enc(subjectId)}` : ''}`
    ),
  remove: (id: string) =>
    apiRequest<void>(`/api/v1/invite-codes/${enc(id)}`, { method: 'DELETE' })
}

export const fillApi = {
  enter: (code: string, scaleCode: string) =>
    apiRequest<FillEnterResult>('/api/v1/fill/enter', {
      method: 'POST',
      body: { scaleCode },
      inviteCode: code,
      auth: false
    }),
  saveResponses: (
    code: string,
    assessmentId: string,
    assessmentVersion: number,
    responses: ResponsePayload[]
  ) =>
    apiRequest<SaveResponsesResult>(`/api/v1/fill/assessments/${enc(assessmentId)}/responses`, {
      method: 'PUT',
      body: { assessmentVersion, responses },
      inviteCode: code,
      auth: false
    }),
  submit: (code: string, assessmentId: string, assessmentVersion: number) =>
    apiRequest<SaveResponsesResult>(
      `/api/v1/fill/assessments/${enc(assessmentId)}/submit`,
      {
        method: 'POST',
        body: { assessmentVersion },
        inviteCode: code,
        auth: false
      }
    ),
  events: (code: string, assessmentId: string, events: OperationEventPayload[]) =>
    apiRequest<void>(`/api/v1/fill/assessments/${enc(assessmentId)}/events`, {
      method: 'POST',
      body: events,
      inviteCode: code,
      auth: false
    }),
  cardImage: (code: string, cardNo: string) =>
    apiRequestBlob(`/api/v1/fill/cards/${enc(cardNo)}`, {
      inviteCode: code,
      auth: false
    })
}
