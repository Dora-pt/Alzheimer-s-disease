<template>
  <div class="timer" role="timer" aria-live="polite">
    <span class="remain">{{ remainSec }} s</span>
    <button type="button" @click="toggle">
      {{ running ? '暂停' : (started ? '继续' : '开始计时') }}
    </button>
    <button v-if="started" type="button" @click="reset">
      重置
    </button>
  </div>
</template>

<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue'

const props = withDefaults(defineProps<{ durationSec?: number }>(), { durationSec: 20 })
const emit = defineEmits<{
  (e: 'update:modelValue', elapsedSec: number): void
  (e: 'done', payload: { elapsedSec: number; timedOut: boolean }): void
}>()

const durationMs = computed(() => Math.max(1, props.durationSec) * 1000)
const running = ref(false)
const started = ref(false)
const now = ref(0)

let accumulated = 0
let segmentStart = 0
let rafId = 0

const elapsed = () => accumulated + (running.value ? now.value - segmentStart : 0)
const remainSec = computed(() => Math.max(0, Math.ceil((durationMs.value - elapsed()) / 1000)))

const emitElapsed = (ms: number) => {
  emit('update:modelValue', Math.min(props.durationSec, Math.round(ms / 1000)))
}

const stopLoop = () => {
  if (rafId) window.cancelAnimationFrame(rafId)
  rafId = 0
}

const tick = () => {
  now.value = window.performance.now()
  const ms = elapsed()
  emitElapsed(ms)
  if (ms >= durationMs.value) {
    finish(true)
    return
  }
  rafId = window.requestAnimationFrame(tick)
}

const start = () => {
  if (running.value) return
  running.value = true
  started.value = true
  segmentStart = window.performance.now()
  now.value = segmentStart
  rafId = window.requestAnimationFrame(tick)
}

const pause = () => {
  if (!running.value) return
  accumulated += window.performance.now() - segmentStart
  running.value = false
  stopLoop()
  emitElapsed(accumulated)
}

const toggle = () => {
  if (running.value) pause()
  else start()
}

const finish = (timedOut: boolean) => {
  running.value = false
  stopLoop()
  if (timedOut) accumulated = durationMs.value
  const elapsedSec = Math.min(props.durationSec, Math.round(accumulated / 1000))
  emitElapsed(accumulated)
  emit('done', { elapsedSec, timedOut })
}

const reset = () => {
  running.value = false
  started.value = false
  accumulated = 0
  stopLoop()
  emitElapsed(0)
}

onUnmounted(stopLoop)
</script>

<style scoped>
.timer {
  display: inline-flex;
  gap: 0.5rem;
  align-items: center;
}
.remain {
  font-variant-numeric: tabular-nums;
  min-width: 3rem;
}
</style>
