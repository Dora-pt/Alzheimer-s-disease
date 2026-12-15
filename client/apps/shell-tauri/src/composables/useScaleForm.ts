import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import {
  clearHiddenAnswers,
  collectItems,
  hydrateAnswers,
  initAnswers,
  isItemVisible,
  requiredProgress,
  toResponseItems,
  validateAnswers,
  type AnswerIssue,
  type AnswerMap,
  type ResponsePayload,
  type ScaleDefinition,
  type ScaleItem,
  type StoredResponse
} from '@r4/renderer'

/**
 * 量表表单状态：渲染器共享的 form.ts 负责条件显隐/校验/收集，
 * 这里只做 Vue 响应式包装与「已隐藏 N 个相关问题」提示。不含任何量表专属逻辑。
 */
export const useScaleForm = () => {
  const definition = ref<ScaleDefinition | null>(null) as Ref<ScaleDefinition | null>
  const answers = ref<AnswerMap>({})
  const hiddenNotice = ref('')
  let noticeTimer: ReturnType<typeof setTimeout> | undefined

  const items = computed<ScaleItem[]>(() =>
    definition.value ? collectItems(definition.value) : []
  )
  const itemTotal = computed(() => items.value.length)

  const isVisible = (item: ScaleItem): boolean => isItemVisible(item, answers.value)

  const progress = computed(() =>
    definition.value
      ? requiredProgress(definition.value, answers.value)
      : { requiredTotal: 0, answeredTotal: 0, pct: 0 }
  )

  const clearHidden = () => {
    if (!definition.value) return
    const cleared = clearHiddenAnswers(definition.value, answers.value)
    if (cleared > 0) {
      hiddenNotice.value = `已隐藏 ${cleared} 个相关问题`
      if (noticeTimer) clearTimeout(noticeTimer)
      noticeTimer = setTimeout(() => {
        hiddenNotice.value = ''
      }, 4000)
    }
  }

  const setDefinition = (def: ScaleDefinition) => {
    definition.value = def
    answers.value = initAnswers(def)
  }

  const hydrate = (responses: StoredResponse[]) => {
    if (!definition.value) return
    answers.value = hydrateAnswers(definition.value, responses)
  }

  const replaceAnswers = (map: AnswerMap) => {
    if (!definition.value) return
    answers.value = { ...initAnswers(definition.value), ...map }
  }

  const validate = (): AnswerIssue[] =>
    definition.value ? validateAnswers(definition.value, answers.value) : []

  const payload = (previouslySaved?: Iterable<string>): ResponsePayload[] =>
    definition.value ? toResponseItems(definition.value, answers.value, previouslySaved) : []

  // VR-04：条件不成立时清空已填值并提示
  watch(answers, clearHidden, { deep: true })

  onScopeDispose(() => {
    if (noticeTimer) clearTimeout(noticeTimer)
  })

  return {
    definition,
    answers,
    items,
    itemTotal,
    isVisible,
    progress,
    hiddenNotice,
    setDefinition,
    hydrate,
    replaceAnswers,
    validate,
    payload
  }
}

export type ScaleFormState = ReturnType<typeof useScaleForm>
