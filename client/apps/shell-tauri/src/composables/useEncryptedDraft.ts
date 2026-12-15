import { onBeforeUnmount, ref, type Ref } from 'vue'
import {
  deleteEncryptedDraft,
  encryptedDraftSupported,
  loadEncryptedDraft,
  saveEncryptedDraft,
  type EncryptedDraft
} from '../services/encrypted-draft'

type DraftState = 'idle' | 'saving' | 'saved' | 'error' | 'unavailable'

export const useEncryptedDraft = <T extends Record<string, unknown>>(
  draftKey: string,
  createDraft: () => EncryptedDraft<T>,
  debounceMs = 500
) => {
  const state = ref<DraftState>(encryptedDraftSupported() ? 'idle' : 'unavailable')
  const lastSavedAt = ref<string | null>(null)
  const errorCode = ref<string | null>(null)
  let timer: ReturnType<typeof setTimeout> | undefined

  const saveNow = async () => {
    if (!encryptedDraftSupported()) {
      state.value = 'unavailable'
      return
    }
    state.value = 'saving'
    errorCode.value = null
    try {
      const draft = createDraft()
      await saveEncryptedDraft(draftKey, draft)
      lastSavedAt.value = draft.updatedAt
      state.value = 'saved'
    } catch (error) {
      state.value = 'error'
      errorCode.value = error instanceof Error ? error.message : String(error)
    }
  }

  const scheduleSave = () => {
    if (!encryptedDraftSupported()) {
      state.value = 'unavailable'
      return
    }
    if (timer) clearTimeout(timer)
    timer = setTimeout(() => void saveNow(), debounceMs)
  }

  const restore = async (): Promise<EncryptedDraft<T> | null> => {
    if (!encryptedDraftSupported()) {
      state.value = 'unavailable'
      return null
    }
    try {
      const draft = await loadEncryptedDraft<T>(draftKey)
      lastSavedAt.value = draft?.updatedAt ?? null
      state.value = draft ? 'saved' : 'idle'
      return draft
    } catch (error) {
      state.value = 'error'
      errorCode.value = error instanceof Error ? error.message : String(error)
      return null
    }
  }

  const remove = async () => {
    if (timer) clearTimeout(timer)
    await deleteEncryptedDraft(draftKey)
    lastSavedAt.value = null
    state.value = 'idle'
  }

  onBeforeUnmount(() => {
    if (timer) clearTimeout(timer)
  })

  return {
    state: state as Ref<DraftState>,
    lastSavedAt,
    errorCode,
    saveNow,
    scheduleSave,
    restore,
    remove
  }
}
