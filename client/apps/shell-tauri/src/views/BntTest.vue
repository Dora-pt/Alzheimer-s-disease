<template>
  <div class="bnt" :class="fontSize === 'large' ? 'text-large' : 'text-normal'">
    <header class="bnt-header">
      <h2>BNT 看图命名测试</h2>
      <button type="button" @click="enterFullscreen">
        进入全屏
      </button>
    </header>

    <CardViewer :label="currentCard.label" />

    <div class="controls">
      <Timer20s :key="index" :duration-sec="20" @done="onDone" />
      <FontSizeSwitch v-model="fontSize" />
    </div>

    <p>当前：{{ index + 1 }} / {{ cardList.length }}</p>
    <p class="note">
      当前使用占位图。正式刺激图卡只从受控本地 assets 目录加载，不进入仓库与任何云端。
    </p>
    <p v-if="message" class="message">
      {{ message }}
    </p>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { CardViewer, Timer20s, FontSizeSwitch } from '@r4/components'

// 占位图卡：真实 BNT 图卡不入公开仓库，src 留空由 CardViewer 渲染占位
const cardList = Array.from({ length: 30 }, (_, i) => ({
  label: `图卡 ${String(i + 1).padStart(2, '0')}（占位）`
}))

const index = ref(0)
const fontSize = ref<'normal' | 'large'>('normal')
const message = ref('')
const currentCard = computed(() => cardList[index.value])

const enterFullscreen = async () => {
  if (!document.fullscreenElement) {
    try {
      await document.documentElement.requestFullscreen()
    } catch {
      message.value = '全屏不可用，已按窗口模式继续。'
    }
  }
}

const exitFullscreen = async () => {
  if (document.fullscreenElement) {
    try {
      await document.exitFullscreen()
    } catch {
      // 退出失败不影响流程
    }
  }
}

const onDone = async ({ timedOut }: { elapsedSec: number; timedOut: boolean }) => {
  if (!timedOut) return
  if (index.value < cardList.length - 1) {
    index.value += 1
  } else {
    message.value = '全部图卡完成'
    await exitFullscreen()
  }
}
</script>

<style scoped>
.bnt {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}
.text-normal { font-size: 16px; }
.text-large { font-size: 22px; }
.bnt-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 1rem;
}
.controls {
  display: flex;
  gap: 1rem;
  align-items: center;
  flex-wrap: wrap;
}
.note {
  color: #868e96;
  font-size: 0.85rem;
}
.message {
  color: #c92a2a;
}
</style>
