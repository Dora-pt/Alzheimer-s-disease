<template>
  <div class="timer" :class="{ urgent: running && remainSec <= 5 }">
    <div class="ring" role="timer" aria-live="polite">
      <svg viewBox="0 0 160 160" aria-hidden="true">
        <circle class="track" cx="80" cy="80" :r="radius" />
        <circle
          class="value"
          cx="80"
          cy="80"
          :r="radius"
          :stroke-dasharray="circumference"
          :stroke-dashoffset="dashOffset"
        />
      </svg>
      <div class="ring-center">
        <strong>{{ remainSec }}</strong>
        <span>秒</span>
        <em>{{ statusLabel }}</em>
      </div>
    </div>

    <div v-if="props.controls" class="controls">
      <button type="button" class="btn btn-primary btn-compact" @click="toggle">
        {{ running ? '暂停' : started ? '继续' : '开始计时' }}
      </button>
      <button
        type="button"
        class="btn btn-secondary btn-compact"
        :disabled="!started"
        @click="reset"
      >
        重置
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'

const props = withDefaults(
  defineProps<{ durationSec?: number; autoStart?: boolean; controls?: boolean }>(),
  { durationSec: 20, autoStart: false, controls: true }
)
const emit = defineEmits<{
  (e: 'update:modelValue', elapsedSec: number): void
  (e: 'done', payload: { elapsedSec: number; timedOut: boolean }): void
}>()

const radius = 70
const circumference = 2 * Math.PI * radius

const durationMs = computed(() => Math.max(1, props.durationSec) * 1000)
const running = ref(false)
const started = ref(false)
const now = ref(0)

let accumulated = 0
let segmentStart = 0
let rafId = 0

const elapsed = () => accumulated + (running.value ? now.value - segmentStart : 0)
const remainSec = computed(() => Math.max(0, Math.ceil((durationMs.value - elapsed()) / 1000)))
const progress = computed(() => Math.min(1, elapsed() / durationMs.value))
const dashOffset = computed(() => circumference * progress.value)
const statusLabel = computed(() =>
  running.value ? '计时中' : started.value ? '已暂停' : '待开始'
)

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
  now.value = 0
  emitElapsed(0)
}

onMounted(() => {
  if (props.autoStart) start()
})

onUnmounted(stopLoop)
</script>

<style scoped>
.timer {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14px;
}

.ring {
  position: relative;
  width: 150px;
  height: 150px;
}

.ring svg {
  width: 100%;
  height: 100%;
  transform: rotate(-90deg);
}

.track,
.value {
  fill: none;
  stroke-width: 9;
}

.track {
  stroke: #e6ece9;
}

.value {
  stroke: var(--brand-500);
  stroke-linecap: round;
  transition: stroke-dashoffset 0.15s linear, stroke 0.2s ease;
}

.urgent .value {
  stroke: #d97706;
}

.ring-center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.ring-center strong {
  font-size: 42px;
  font-weight: 650;
  letter-spacing: -0.02em;
  color: var(--ink-900);
  font-variant-numeric: tabular-nums;
}

.ring-center span {
  margin-top: 4px;
  color: var(--ink-400);
  font-size: 12px;
}

.ring-center em {
  margin-top: 7px;
  padding: 2px 8px;
  border-radius: 99px;
  background: #f0f5f3;
  color: var(--brand-700);
  font-size: 10.5px;
  font-style: normal;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.urgent .ring-center em {
  background: #fdf4e3;
  color: #9a5b07;
}

.urgent .ring-center strong {
  color: #b45309;
}

.controls {
  display: flex;
  gap: 8px;
}

.btn-compact {
  height: 34px;
  padding: 0 14px;
  font-size: 13px;
}
</style>
