<template>
  <div class="card-viewer">
    <figure class="card-frame">
      <img v-if="src && !failed" :src="src" :alt="label" @error="failed = true" />
      <div v-else class="placeholder">
        <span class="badge">占位图</span>
        <span class="label">{{ label }}</span>
        <span class="hint">正式刺激图卡从本地受控目录加载，不进入仓库与云端</span>
      </div>
      <figcaption class="corner">{{ label }}</figcaption>
    </figure>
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

.card-frame {
  position: relative;
  width: min(100%, 560px);
  aspect-ratio: 4 / 3;
  max-height: 62vh;
  margin: 0;
  padding: 14px;
  border-radius: 12px;
  background: #fff;
  box-shadow:
    0 30px 60px -30px rgba(0, 0, 0, 0.55),
    0 2px 10px rgba(0, 0, 0, 0.18);
}

img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  border-radius: 4px;
}

.placeholder {
  position: relative;
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 24px;
  border: 1px dashed #c4cfcb;
  border-radius: 6px;
  background: radial-gradient(circle at center, #f8faf9 0%, #f1f5f3 100%);
  color: var(--ink-700);
  text-align: center;
  overflow: hidden;
}

.placeholder::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(15, 95, 88, 0.09) 1px, transparent 1px);
  background-size: 18px 18px;
  opacity: 0.7;
}

.badge,
.label,
.hint {
  position: relative;
}

.badge {
  padding: 3px 9px;
  border-radius: 99px;
  background: #e7efec;
  color: #4d625d;
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.12em;
}

.label {
  font-family: var(--font-serif);
  font-size: clamp(20px, 2.4vw, 28px);
  font-weight: 700;
  letter-spacing: 0.04em;
  color: #1c2b29;
}

.hint {
  max-width: 26em;
  color: var(--ink-400);
  font-size: 12px;
  line-height: 1.7;
}

.corner {
  position: absolute;
  right: 22px;
  bottom: 18px;
  color: #b0bcb8;
  font-size: 10.5px;
  letter-spacing: 0.1em;
}
</style>
