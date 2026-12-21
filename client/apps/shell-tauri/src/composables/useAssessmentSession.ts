import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { AnswerMap, ResponsePayload } from '@r4/renderer'
import { ApiError } from '../services/api'
import type { SaveResponsesResult } from '../services/types'
import { describeError, formatClock } from '../utils/format'
import { useOnline } from './useOnline'
import {
  encryptedDraftSupported,
  type EncryptedDraft,
  type SyncFailureEntry
} from '../services/encrypted-draft'
import { useEncryptedDraft } from './useEncryptedDraft'

export type SaveState = 'idle' | 'dirty' | 'saving' | 'saved' | 'offline' | 'error' | 'conflict'

export type SessionConfig = {
  assessmentId: string
  scaleCode: string
  scaleVersion: string
  draftKey: string
  initialVersion: number
  initialSavedCodes: Iterable<string>
  readonly?: boolean
  autoSaveMs?: number
  collectAnswers: () => AnswerMap
  replaceAnswers: (answers: AnswerMap) => void
  collectPayload: (previouslySaved: Iterable<string>) => ResponsePayload[]
  saveRemote: (
    assessmentId: string,
    assessmentVersion: number,
    payload: ResponsePayload[]
  ) => Promise<SaveResponsesResult>
  submitRemote: (assessmentId: string, assessmentVersion: number) => Promise<SaveResponsesResult>
}

const RETRY_DELAYS_MS = [5000, 15000, 30000, 60000, 120000, 300000] as const
const FAILURE_LOG_LIMIT = 20

/**
 * 量表作答会话：2s 防抖自动保存、版本递增、断网加密草稿暂存、联网/定时补传、
 * 409 冲突挂起、提交前先落草稿。令牌不落盘，草稿只经 Windows DPAPI 加密写入（R3 模块）。
 */
export const useAssessmentSession = (config: SessionConfig) => {
  const autoSaveMs = config.autoSaveMs ?? 2000
  const { online } = useOnline()

  const version = ref(config.initialVersion)
  const readonly = ref(config.readonly ?? false)
  const submitted = ref(false)
  const saveState = ref<SaveState>('idle')
  const lastSavedAt = ref<string | null>(null)
  const saveError = ref('')
  const conflictVersion = ref<number | null>(null)
  const pendingOffline = ref(false)
  const retryAttempt = ref(0)
  const failureLog = ref<SyncFailureEntry[]>([])
  const submitting = ref(false)
  const draftSupported = encryptedDraftSupported()

  const savedCodes = new Set<string>(config.initialSavedCodes)
  let autoTimer: ReturnType<typeof setTimeout> | undefined
  let retryTimer: ReturnType<typeof setTimeout> | undefined
  let inflight: Promise<boolean> | null = null
  let enabled = false

  const draft = useEncryptedDraft<AnswerMap>(
    config.draftKey,
    (): EncryptedDraft<AnswerMap> => ({
      schemaVersion: 1,
      assessmentId: config.assessmentId,
      assessmentVersion: version.value,
      scaleCode: config.scaleCode,
      scaleVersion: config.scaleVersion,
      answers: config.collectAnswers(),
      updatedAt: new Date().toISOString(),
      sync: {
        retryAttempt: retryAttempt.value,
        failures: failureLog.value.slice(-FAILURE_LOG_LIMIT)
      }
    }),
    500
  )

  const clearServerTimers = () => {
    if (autoTimer) {
      clearTimeout(autoTimer)
      autoTimer = undefined
    }
    if (retryTimer) {
      clearTimeout(retryTimer)
      retryTimer = undefined
    }
  }

  const persistLocalDraft = () => {
    if (!draftSupported) return
    draft.scheduleSave()
  }

  const retryDelay = (): number =>
    RETRY_DELAYS_MS[Math.min(Math.max(retryAttempt.value - 1, 0), RETRY_DELAYS_MS.length - 1)]

  const recordFailure = (entry: Omit<SyncFailureEntry, 'occurredAt' | 'attempt'>) => {
    failureLog.value = [
      ...failureLog.value,
      {
        occurredAt: new Date().toISOString(),
        attempt: retryAttempt.value,
        ...entry
      }
    ].slice(-FAILURE_LOG_LIMIT)
  }

  const scheduleRetry = () => {
    if (retryTimer) clearTimeout(retryTimer)
    retryTimer = setTimeout(() => {
      if (
        pendingOffline.value &&
        online.value &&
        (saveState.value === 'offline' || saveState.value === 'error')
      ) {
        void saveNow()
      }
    }, retryDelay())
  }

  const applySaved = (result: SaveResponsesResult, nextSaved: Set<string>) => {
    version.value = result.assessmentVersion
    savedCodes.clear()
    for (const code of nextSaved) savedCodes.add(code)
    pendingOffline.value = false
    retryAttempt.value = 0
    lastSavedAt.value = formatClock()
    saveState.value = 'saved'
    saveError.value = ''
  }

  const classifyFailure = (error: unknown): boolean => {
    if (error instanceof ApiError) {
      if (error.isConflict) {
        conflictVersion.value = error.conflictVersion ?? version.value
        saveState.value = 'conflict'
        // 本地改动保留为加密草稿，避免用户输入丢失
        persistLocalDraft()
        return true
      }
      const retryable =
        error.isNetwork || error.status === 408 || error.status === 429 || error.status >= 500
      if (retryable) {
        retryAttempt.value += 1
        pendingOffline.value = true
        saveState.value = error.isNetwork ? 'offline' : 'error'
        saveError.value = describeError(error, '服务暂不可用，系统将自动重试')
        recordFailure({ code: error.code, status: error.status, retryable: true })
        persistLocalDraft()
        scheduleRetry()
        return true
      }
      recordFailure({ code: error.code, status: error.status, retryable: false })
    }
    saveState.value = 'error'
    saveError.value = describeError(error, '保存失败，请稍后重试')
    if (!(error instanceof ApiError)) {
      recordFailure({ code: 'UNEXPECTED_ERROR', status: 0, retryable: false })
    }
    persistLocalDraft()
    return true
  }

  const doSave = async (): Promise<boolean> => {
    if (!enabled || readonly.value) return false
    if (saveState.value === 'conflict') return false
    if (!online.value) {
      retryAttempt.value += 1
      pendingOffline.value = true
      saveState.value = 'offline'
      recordFailure({ code: 'CLIENT_OFFLINE', status: 0, retryable: true })
      persistLocalDraft()
      scheduleRetry()
      return false
    }
    if (inflight) return inflight
    if (autoTimer) {
      clearTimeout(autoTimer)
      autoTimer = undefined
    }
    saveState.value = 'saving'
    saveError.value = ''
    inflight = (async () => {
      const payload = config.collectPayload(savedCodes)
      const nextSaved = new Set(
        payload.filter((item) => item.value !== null).map((item) => item.itemCode)
      )
      try {
        const result = await config.saveRemote(config.assessmentId, version.value, payload)
        applySaved(result, nextSaved)
        if (retryTimer) {
          clearTimeout(retryTimer)
          retryTimer = undefined
        }
        await draft.remove().catch(() => undefined)
        return true
      } catch (error) {
        classifyFailure(error)
        return false
      }
    })()
    try {
      return await inflight
    } finally {
      inflight = null
    }
  }

  /** 手动/自动保存入口；无改动时不发请求。 */
  const saveNow = async (): Promise<boolean> => {
    if (readonly.value) return false
    if (saveState.value === 'idle' || saveState.value === 'saved') return true
    return doSave()
  }

  const scheduleAutoSave = () => {
    if (autoTimer) clearTimeout(autoTimer)
    autoTimer = setTimeout(() => {
      void saveNow()
    }, autoSaveMs)
  }

  /** 表单 answers 变化时调用。 */
  const noteChange = () => {
    if (!enabled || readonly.value) return
    if (saveState.value === 'conflict') return
    if (!online.value) {
      pendingOffline.value = true
      saveState.value = 'offline'
      persistLocalDraft()
      return
    }
    if (saveState.value !== 'saving') saveState.value = 'dirty'
    scheduleAutoSave()
    persistLocalDraft()
  }

  const isConflict = (): boolean => saveState.value === 'conflict'

  const submitNow = async (): Promise<{ ok: boolean; message: string }> => {
    if (readonly.value) return { ok: false, message: '量表已提交或已锁定，无法修改' }
    if (saveState.value === 'conflict') {
      return { ok: false, message: '量表已被他人更新，请先加载最新数据' }
    }
    if (submitting.value) return { ok: false, message: '正在提交，请稍候' }
    if (!online.value) {
      pendingOffline.value = true
      saveState.value = 'offline'
      persistLocalDraft()
      return { ok: false, message: '当前处于离线状态，草稿已暂存，联网后再提交' }
    }
    submitting.value = true
    try {
      if (
        saveState.value === 'dirty' ||
        saveState.value === 'saving' ||
        saveState.value === 'error' ||
        pendingOffline.value
      ) {
        const saved = await doSave()
        if (!saved) {
          if (isConflict()) {
            return { ok: false, message: '量表已被他人更新，请先加载最新数据' }
          }
          return { ok: false, message: saveError.value || '保存草稿失败，未提交' }
        }
      }
      saveState.value = 'saving'
      saveError.value = ''
      const result = await config.submitRemote(config.assessmentId, version.value)
      version.value = result.assessmentVersion
      submitted.value = true
      readonly.value = true
      pendingOffline.value = false
      clearServerTimers()
      lastSavedAt.value = formatClock()
      saveState.value = 'saved'
      await draft.remove().catch(() => undefined)
      return { ok: true, message: '提交成功' }
    } catch (error) {
      classifyFailure(error)
      if (isConflict()) {
        return { ok: false, message: '量表已被他人更新，请先加载最新数据' }
      }
      if (saveState.value === 'offline') {
        return { ok: false, message: '网络中断，草稿已暂存，联网后请重新提交' }
      }
      return { ok: false, message: saveError.value || '提交失败，请稍后重试' }
    } finally {
      submitting.value = false
    }
  }

  /**
   * 加载最新服务端数据后调用：重置版本号/已落库条目/冲突状态。
   * 调用方需先把最新作答水合进表单（本地未保存修改将被丢弃）。
   */
  const resetFromServer = (
    serverVersion: number,
    serverSavedCodes: Iterable<string>,
    stillReadonly = false
  ) => {
    clearServerTimers()
    version.value = serverVersion
    savedCodes.clear()
    for (const code of serverSavedCodes) savedCodes.add(code)
    conflictVersion.value = null
    pendingOffline.value = false
    retryAttempt.value = 0
    failureLog.value = []
    saveError.value = ''
    saveState.value = 'idle'
    readonly.value = stillReadonly
    submitted.value = false
    enabled = true
    void draft.remove().catch(() => undefined)
  }

  /**
   * 启动会话：尝试恢复同版本加密草稿。返回 restored/stale/none。
   * 版本或量表不一致的旧草稿直接丢弃。
   */
  const start = async (): Promise<'none' | 'restored' | 'stale'> => {
    if (readonly.value) {
      enabled = true
      return 'none'
    }
    const restored = await draft.restore()
    if (!restored) {
      enabled = true
      return 'none'
    }
    if (
      restored.assessmentId !== config.assessmentId ||
      restored.assessmentVersion !== version.value ||
      restored.scaleCode !== config.scaleCode
    ) {
      await draft.remove().catch(() => undefined)
      enabled = true
      return 'stale'
    }
    config.replaceAnswers(restored.answers)
    retryAttempt.value = restored.sync?.retryAttempt ?? 0
    failureLog.value = restored.sync?.failures.slice(-FAILURE_LOG_LIMIT) ?? []
    enabled = true
    pendingOffline.value = true
    saveState.value = online.value ? 'dirty' : 'offline'
    persistLocalDraft()
    if (online.value) scheduleAutoSave()
    return 'restored'
  }

  const onBeforeUnload = (event: BeforeUnloadEvent) => {
    if (
      enabled &&
      !readonly.value &&
      (saveState.value === 'dirty' ||
        saveState.value === 'saving' ||
        saveState.value === 'offline' ||
        saveState.value === 'error' ||
        pendingOffline.value)
    ) {
      event.preventDefault()
      event.returnValue = ''
    }
  }

  watch(online, (isOnline) => {
    if (!enabled || readonly.value) return
    if (!isOnline) {
      if (saveState.value === 'dirty' || saveState.value === 'saving') {
        pendingOffline.value = true
        saveState.value = 'offline'
        persistLocalDraft()
      }
      return
    }
    if (saveState.value === 'offline' || (saveState.value === 'error' && pendingOffline.value)) {
      void saveNow()
    }
  })

  onMounted(() => window.addEventListener('beforeunload', onBeforeUnload))
  onBeforeUnmount(() => {
    clearServerTimers()
    window.removeEventListener('beforeunload', onBeforeUnload)
  })

  const statusText = computed(() => {
    switch (saveState.value) {
      case 'saving':
        return '正在保存…'
      case 'saved':
        return lastSavedAt.value ? `已保存 ${lastSavedAt.value}` : '已保存'
      case 'dirty':
        return online.value ? '有未保存的修改' : '已本地暂存草稿'
      case 'offline':
        return draftSupported
          ? `已本地暂存草稿（离线，第 ${retryAttempt.value} 次重试）`
          : '离线，无法本地暂存'
      case 'conflict':
        return '版本冲突，需重新加载'
      case 'error':
        return pendingOffline.value
          ? `${saveError.value || '保存失败'}；将在 ${Math.ceil(retryDelay() / 1000)} 秒后重试`
          : saveError.value || '保存失败'
      default:
        return lastSavedAt.value ? `已保存 ${lastSavedAt.value}` : ''
    }
  })

  return {
    version,
    readonly,
    submitted,
    saveState,
    lastSavedAt,
    saveError,
    conflictVersion,
    pendingOffline,
    retryAttempt,
    failureLog,
    submitting,
    online,
    draftSupported,
    statusText,
    noteChange,
    saveNow,
    submitNow,
    resetFromServer,
    start
  }
}

export type AssessmentSession = ReturnType<typeof useAssessmentSession>
