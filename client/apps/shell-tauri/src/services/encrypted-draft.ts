import { invoke } from '@tauri-apps/api/core'

export type EncryptedDraft<T extends Record<string, unknown>> = {
  schemaVersion: 1
  assessmentId: string
  assessmentVersion: number
  scaleCode: string
  scaleVersion: string
  answers: T
  updatedAt: string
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
  if (
    draft.schemaVersion !== 1 ||
    typeof draft.assessmentId !== 'string' ||
    typeof draft.assessmentVersion !== 'number' ||
    typeof draft.scaleCode !== 'string' ||
    typeof draft.scaleVersion !== 'string' ||
    typeof draft.answers !== 'object' ||
    draft.answers === null ||
    typeof draft.updatedAt !== 'string'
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
