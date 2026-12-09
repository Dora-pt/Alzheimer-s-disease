<template>
  <div class="card-viewer">
    <img v-if="src && !failed" :src="src" :alt="label" @error="failed = true" />
    <div v-else class="placeholder">
      <span class="label">{{ label }}</span>
      <span class="hint">占位图（正式图卡不进入公开仓库）</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'

const props = defineProps<{
  src?: string
  label: string
}>()

const failed = ref(false)
watch(() => props.src, () => { failed.value = false })
</script>

<style scoped>
.card-viewer {
  display: grid;
  place-items: center;
}
img {
  max-width: min(80vw, 480px);
  max-height: 60vh;
  object-fit: contain;
}
.placeholder {
  width: min(80vw, 360px);
  height: min(60vh, 360px);
  background: #f1f3f5;
  border: 1px dashed #adb5bd;
  border-radius: 8px;
  display: grid;
  place-content: center;
  gap: 0.5rem;
  text-align: center;
  color: #495057;
}
.label {
  font-size: 1.25rem;
  font-weight: 600;
}
.hint {
  font-size: 0.8rem;
  color: #868e96;
}
</style>
