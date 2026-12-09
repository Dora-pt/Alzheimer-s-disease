<template>
  <div class="bnt-page">
    <header class="page-head">
      <div>
        <p class="eyebrow">图卡测试 · BNT</p>
        <h2>看图命名测试</h2>
        <div class="chip-row">
          <span class="chip">30 张图卡</span>
          <span class="chip">单卡限时 20 秒</span>
          <span class="chip chip-muted">当前为占位图卡</span>
        </div>
      </div>
      <div class="head-actions">
        <span class="font-label">字号</span>
        <FontSizeSwitch v-model="fontSize" />
        <button type="button" class="btn btn-secondary" @click="enterFullscreen">
          <svg viewBox="0 0 24 24" class="icon" aria-hidden="true">
            <path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5" />
          </svg>
          全屏
        </button>
      </div>
    </header>

    <div class="console" :class="fontSize === 'large' ? 'text-large' : 'text-normal'">
      <section class="stage">
        <div class="stage-top">
          <span class="stage-name">图卡 {{ currentCode }}</span>
          <span class="stage-count">{{ index + 1 }} / {{ cardList.length }}</span>
        </div>

        <div class="stage-body">
          <CardViewer :label="currentCard.label" />
        </div>

        <div class="stage-progress">
          <i :style="{ width: `${((index + 1) / cardList.length) * 100}%` }" />
        </div>
      </section>

      <aside class="side">
        <div class="side-block">
          <p class="side-label">本卡计时</p>
          <Timer20s :key="index" :duration-sec="20" @done="onDone" />
        </div>

        <div class="side-block">
          <p class="side-label">进度</p>
          <div class="dots" aria-hidden="true">
            <span
              v-for="(_, dotIndex) in cardList"
              :key="dotIndex"
              class="dot"
              :class="{ done: dotIndex < index, current: dotIndex === index }"
            />
          </div>
        </div>

        <div class="side-tip">
          <strong>计时规则</strong>
          <p>20 秒内未作答将自动进入下一张；需要暂停时点击「暂停」，计时与作答事件由系统留痕。</p>
        </div>

        <p class="note">
          当前使用占位图。正式刺激图卡只从受控本地目录加载，不进入仓库与任何云端。
        </p>
      </aside>
    </div>

    <p v-if="message" class="stage-message" role="status">{{ message }}</p>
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
const currentCode = computed(() => String(index.value + 1).padStart(2, '0'))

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
.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.font-label {
  color: var(--ink-400);
  font-size: 12px;
}

.icon {
  width: 16px;
  height: 16px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.8;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.console {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 20px;
  align-items: stretch;
}

/* ---------- 图卡舞台 ---------- */
.stage {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-height: 600px;
  padding: 18px 18px 20px;
  border-radius: var(--radius-lg);
  background:
    radial-gradient(circle at 50% 0%, rgba(124, 201, 191, 0.1), transparent 55%),
    linear-gradient(180deg, #10201f 0%, #0a1514 100%);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.07),
    0 24px 48px -32px rgba(5, 25, 23, 0.8);
}

.stage-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  color: #b9cbc7;
  font-size: 12px;
  letter-spacing: 0.12em;
}

.stage-name {
  text-transform: uppercase;
}

.stage-count {
  padding: 3px 10px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.08);
  color: #dcece9;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.06em;
}

.stage-body {
  flex: 1;
  display: grid;
  place-items: center;
  padding: 8px 0;
}

.stage-progress {
  height: 4px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.1);
  overflow: hidden;
}

.stage-progress i {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, var(--brand-500), var(--brand-300));
  transition: width 0.3s ease;
}

/* ---------- 侧栏 ---------- */
.side {
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding: 22px;
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  background: var(--paper);
  box-shadow: var(--shadow-sm);
}

.side-label {
  margin-bottom: 12px;
  color: var(--ink-400);
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 0.12em;
}

.dots {
  display: grid;
  grid-template-columns: repeat(10, 1fr);
  gap: 6px;
}

.dot {
  height: 8px;
  border-radius: 2px;
  background: #e5ebe9;
}

.dot.done {
  background: var(--brand-300);
}

.dot.current {
  background: var(--brand-600);
  box-shadow: 0 0 0 2px rgba(20, 149, 138, 0.18);
}

.side-tip {
  padding: 14px;
  border-radius: 10px;
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
}

.side-tip strong {
  display: block;
  color: var(--brand-800);
  font-size: 12.5px;
}

.side-tip p {
  margin-top: 5px;
  color: #4b615d;
  font-size: 12px;
  line-height: 1.75;
}

.note {
  margin-top: auto;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
  color: var(--ink-400);
  font-size: 11.5px;
  line-height: 1.7;
}

.stage-message {
  margin-top: 16px;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
  color: var(--brand-800);
  font-size: 13px;
}

.text-normal {
  font-size: 15px;
}

.text-large {
  font-size: 19px;
}

@media (max-width: 980px) {
  .console {
    grid-template-columns: 1fr;
  }
  .stage {
    min-height: 460px;
  }
}
</style>
