// 统一 HTTP 客户端：信封拆包、Bearer 头、X-Request-Id、X-Invite-Code（只走请求头）、
// 超时与断网分类、401 统一登出。访问令牌仅保存在模块内存与 sessionStorage（当前标签页会话），
// 不写 localStorage/配置文件；短时免登录凭据只存在于服务端下发的 HttpOnly Cookie。

export type FieldViolation = { field: string; message: string }

type Envelope<T> = {
  code?: string
  message?: string
  data?: T
  traceId?: string
  fieldErrors?: FieldViolation[] | null
}

const defaultApiBase = (): string => {
  const isTauri = typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window
  if (!isTauri && typeof window !== 'undefined' && /^https?:$/.test(window.location.protocol)) {
    return `${window.location.protocol}//${window.location.hostname}:8080`
  }
  return 'http://localhost:8080'
}

const API_BASE = (
  (import.meta.env.VITE_API_BASE_URL as string | undefined) || defaultApiBase()
).replace(/\/+$/, '')

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly traceId: string | null
  readonly fieldErrors: FieldViolation[]
  readonly data: unknown
  readonly isNetwork: boolean
  readonly isTimeout: boolean

  constructor(init: {
    status: number
    code: string
    message: string
    traceId?: string | null
    fieldErrors?: FieldViolation[]
    data?: unknown
    isNetwork?: boolean
    isTimeout?: boolean
  }) {
    super(init.message)
    this.name = 'ApiError'
    this.status = init.status
    this.code = init.code
    this.traceId = init.traceId ?? null
    this.fieldErrors = init.fieldErrors ?? []
    this.data = init.data
    this.isNetwork = init.isNetwork ?? false
    this.isTimeout = init.isTimeout ?? false
  }

  get isConflict(): boolean {
    return this.status === 409 && this.code === 'ASSESSMENT_VERSION_CONFLICT'
  }

  get conflictVersion(): number | null {
    if (!this.isConflict) return null
    const data = this.data as { currentVersion?: unknown } | null | undefined
    return typeof data?.currentVersion === 'number' ? data.currentVersion : null
  }
}

let authToken: string | null = null
let unauthorizedHandler: (() => void) | null = null

export const setAuthToken = (token: string | null) => {
  authToken = token
}

export const onUnauthorized = (handler: (() => void) | null) => {
  unauthorizedHandler = handler
}

const newRequestId = (): string => {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `req-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}

export type RequestOptions = {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  auth?: boolean
  inviteCode?: string
  timeoutMs?: number
}

const isFormData = (value: unknown): value is FormData =>
  typeof FormData !== 'undefined' && value instanceof FormData

const parseJson = async (response: Response): Promise<unknown> => {
  try {
    return await response.json()
  } catch {
    return null
  }
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const {
    method = 'GET',
    body,
    auth = true,
    inviteCode,
    timeoutMs = 15000
  } = options

  const headers: Record<string, string> = {
    Accept: 'application/json',
    'X-Request-Id': newRequestId()
  }
  const formBody = isFormData(body)
  if (body !== undefined && !formBody) headers['Content-Type'] = 'application/json'
  if (auth && authToken) headers.Authorization = `Bearer ${authToken}`
  if (inviteCode) headers['X-Invite-Code'] = inviteCode

  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeoutMs)
  let response: Response
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method,
      headers,
      credentials: 'include',
      body: formBody ? body : body === undefined ? undefined : JSON.stringify(body),
      signal: controller.signal
    })
  } catch (error) {
    const aborted = error instanceof Error && error.name === 'AbortError'
    if (aborted) {
      throw new ApiError({
        status: 0,
        code: 'NETWORK_TIMEOUT',
        message: '请求超时，请检查网络后重试',
        isNetwork: true,
        isTimeout: true
      })
    }
    throw new ApiError({
      status: 0,
      code: 'NETWORK_ERROR',
      message: '无法连接服务器，请检查网络或服务状态',
      isNetwork: true
    })
  } finally {
    clearTimeout(timer)
  }

  const envelope = (await parseJson(response)) as Envelope<T> | null
  if (!response.ok || !envelope || envelope.code !== 'OK') {
    const code = envelope?.code || `HTTP_${response.status}`
    const apiError = new ApiError({
      status: response.status,
      code,
      message: envelope?.message || `请求失败（HTTP ${response.status}）`,
      traceId: envelope?.traceId ?? null,
      fieldErrors: envelope?.fieldErrors ?? [],
      data: envelope?.data
    })
    // 登录接口自身的 401 是“账号或密码错误”，不算会话失效
    if (response.status === 401 && code === 'AUTH_UNAUTHORIZED' && auth && unauthorizedHandler) {
      unauthorizedHandler()
    }
    throw apiError
  }
  return envelope.data as T
}

export async function apiRequestBlob(path: string, options: RequestOptions = {}): Promise<Blob> {
  const { auth = true, inviteCode, timeoutMs = 15000 } = options

  const headers: Record<string, string> = { 'X-Request-Id': newRequestId() }
  if (auth && authToken) headers.Authorization = `Bearer ${authToken}`
  if (inviteCode) headers['X-Invite-Code'] = inviteCode

  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeoutMs)
  let response: Response
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method: 'GET',
      headers,
      credentials: 'include',
      signal: controller.signal
    })
  } catch (error) {
    const aborted = error instanceof Error && error.name === 'AbortError'
    if (aborted) {
      throw new ApiError({
        status: 0,
        code: 'NETWORK_TIMEOUT',
        message: '请求超时，请检查网络后重试',
        isNetwork: true,
        isTimeout: true
      })
    }
    throw new ApiError({
      status: 0,
      code: 'NETWORK_ERROR',
      message: '无法连接服务器，请检查网络或服务状态',
      isNetwork: true
    })
  } finally {
    clearTimeout(timer)
  }

  if (!response.ok) {
    const envelope = (await parseJson(response)) as Envelope<unknown> | null
    const code = envelope?.code || `HTTP_${response.status}`
    throw new ApiError({
      status: response.status,
      code,
      message: envelope?.message || `请求失败（HTTP ${response.status}）`,
      traceId: envelope?.traceId ?? null,
      fieldErrors: envelope?.fieldErrors ?? [],
      data: envelope?.data
    })
  }
  return response.blob()
}

export const isInviteInvalid = (error: unknown): boolean =>
  error instanceof ApiError && error.code === 'INVITE_CODE_INVALID'
