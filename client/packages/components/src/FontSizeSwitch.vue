<template>
  <div class="font-switch" role="group" aria-label="字号切换">
    <button
      type="button"
      class="seg"
      :class="{ active: modelValue === 'normal' }"
      :aria-pressed="modelValue === 'normal'"
      @click="setSize('normal')"
    >
      <span class="aa aa-sm" aria-hidden="true">A</span>
      标准
    </button>
    <button
      type="button"
      class="seg"
      :class="{ active: modelValue === 'large' }"
      :aria-pressed="modelValue === 'large'"
      @click="setSize('large')"
    >
      <span class="aa aa-lg" aria-hidden="true">A</span>
      大字号
    </button>
  </div>
</template>

<script setup lang="ts">
type FontSize = 'normal' | 'large'

defineProps<{ modelValue: FontSize }>()
const emit = defineEmits<{ (e: 'update:modelValue', value: FontSize): void }>()

const setSize = (value: FontSize) => {
  emit('update:modelValue', value)
}
</script>

<style scoped>
.font-switch {
  display: inline-flex;
  padding: 3px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: #eef2f0;
  gap: 2px;
}

.seg {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 12px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: var(--ink-500);
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
  transition: background-color 0.15s ease, color 0.15s ease, box-shadow 0.15s ease;
}

.seg:hover {
  color: var(--brand-800);
}

.seg.active {
  background: #fff;
  color: var(--brand-800);
  box-shadow: 0 1px 2px rgba(16, 32, 40, 0.12);
}

.aa {
  font-family: var(--font-serif);
  line-height: 1;
  color: currentColor;
}

.aa-sm {
  font-size: 12px;
}

.aa-lg {
  font-size: 15px;
  font-weight: 700;
}
</style>
