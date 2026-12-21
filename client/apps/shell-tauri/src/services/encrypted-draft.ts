import { invoke } from '@tauri-apps/api/core'

export type SyncFailureEntry = {
  occurredAt: string
  attempt: number
  code: string
  status: number
  retryable: boolean
}

export type DraftSyncState = {
  retryAttempt: number
  failures: SyncFailureEntry[]
}

export type EncryptedDraft<T extends Record<string, unknown>> = {
  schemaVersion: 1
  assessmentId: string
  assessmentVersion: number
  scaleCode: string
  scaleVersion: string
  answers: T
  updatedAt: string
  sync?: DraftSyncState
}

const DRAFT_KEY_RE = /^[A-Za-z0-9._-]{1,128}$/

const assertDraftKey = (draftKey: string) => {
  if (!DRAFT_KEY_RE.test(draftKey)) throw new Error('DRAFT_INVALID_KEY')
}

export const encryptedDraftSupported = (): boolean =>
  typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window

export const saveEncryptedDraft = async <T extends Record<string, unknown>>(
  draftKey: string,
  draft: EncryptedDraft<T>
): Promise<void> => {
  assertDraftKey(draftKey)
  if (!encryptedDraftSupported()) throw new Error('DRAFT_DPAPI_UNAVAILABLE')
  await invoke('save_encrypted_draft', {
    draftKey,
    plaintext: JSON.stringify(draft)
  })
}

export const loadEncryptedDraft = async <T extends Record<string, unknown>>(
  draftKey: string
): Promise<EncryptedDraft<T> | null> => {
  assertDraftKey(draftKey)
  if (!encryptedDraftSupported()) throw new Error('DRAFT_DPAPI_UNAVAILABLE')
  const raw = await invoke<string | null>('load_encrypted_draft', { draftKey })
  if (raw === null) return null
  const draft = JSON.parse(raw) as Partial<EncryptedDraft<T>>
  const syncValid =
    draft.sync === undefined ||
    (typeof draft.sync === 'object' &&
      draft.sync !== null &&
      Number.isInteger(draft.sync.retryAttempt) &&
      draft.sync.retryAttempt >= 0 &&
      Array.isArray(draft.sync.failures) &&
      draft.sync.failures.every(
        (entry) =>
          typeof entry === 'object' &&
          entry !== null &&
          typeof entry.occurredAt === 'string' &&
          Number.isInteger(entry.attempt) &&
          typeof entry.code === 'string' &&
          typeof entry.status === 'number' &&
          typeof entry.retryable === 'boolean'
      ))
  if (
    draft.schemaVersion !== 1 ||
    typeof draft.assessmentId !== 'string' ||
    typeof draft.assessmentVersion !== 'number' ||
    typeof draft.scaleCode !== 'string' ||
    typeof draft.scaleVersion !== 'string' ||
    typeof draft.answers !== 'object' ||
    draft.answers === null ||
    typeof draft.updatedAt !== 'string' ||
    !syncValid
  ) {
    throw new Error('DRAFT_INVALID_PAYLOAD')
  }
  return draft as EncryptedDraft<T>
}

export const deleteEncryptedDraft = async (draftKey: string): Promise<void> => {
  assertDraftKey(draftKey)
  if (!encryptedDraftSupported()) throw new Error('DRAFT_DPAPI_UNAVAILABLE')
  await invoke('delete_encrypted_draft', { draftKey })
}
