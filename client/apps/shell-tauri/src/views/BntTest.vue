<template>
  <div class="bnt-page">
    <header class="page-head">
      <div>
        <p class="eyebrow">图卡测试 · BNT</p>
        <h2>看图命名测试</h2>
        <div class="chip-row">
          <span class="chip">30 张图卡</span>
          <span class="chip">单阶段限时 20 秒</span>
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
          <span class="stage-name">图卡 {{ currentCard.no }}</span>
          <span class="stage-count">{{ index + 1 }} / {{ cardList.length }}</span>
        </div>

        <div class="stage-body">
          <div class="stage-stack">
            <CardViewer :label="`图卡 ${currentCard.no}（占位）`" />

            <div v-if="stage === 1" class="cue-banner">
              <span class="cue-tag">提示 A · 语义提示</span>
              <strong>{{ currentCard.cue }}</strong>
            </div>

            <div v-else-if="stage === 2" class="choice-row">
              <span class="cue-tag">提示 B · 三选一辨认</span>
              <div class="choice-list">
                <button
                  v-for="(choice, choiceIndex) in currentCard.choices"
                  :key="choice"
                  type="button"
                  class="choice"
                  :class="{ picked: picked[index] === String.fromCharCode(65 + choiceIndex) }"
                  @click="pickChoice(String.fromCharCode(65 + choiceIndex), choice)"
                >
                  <span class="choice-key">{{ String.fromCharCode(65 + choiceIndex) }}</span>
                  <span class="choice-text">{{ choice }}</span>
                </button>
              </div>
            </div>

            <div v-else-if="stage === 3" class="ended-banner">
              本卡计时结束，请在右侧完成评分
            </div>
          </div>
        </div>

        <div class="stage-progress">
          <i :style="{ width: `${((index + 1) / cardList.length) * 100}%` }" />
        </div>
      </section>

      <aside class="side">
        <div class="side-block">
          <div class="side-head">
            <p class="side-label">本卡计时</p>
            <span class="stage-badge">{{ stageLabel }}</span>
          </div>
          <Timer20s
            v-if="stage < 3"
            :key="`${index}-${stage}`"
            :duration-sec="20"
            auto-start
            @done="onDone"
          />
          <div v-else class="timer-ended">
            <strong>20 秒已到</strong>
            <span>请依据受试者在当前提示阶段的表现评分</span>
          </div>
          <button
            v-if="stage < 2"
            type="button"
            class="btn btn-secondary tip-btn"
            @click="giveHintEarly"
          >
            {{ stage === 0 ? '提前给提示 A（语义提示）' : '提前给提示 B（三选一）' }}
          </button>
        </div>

        <div class="side-block">
          <p class="side-label">本卡评分</p>
          <div class="score-grid">
            <button
              v-for="option in scoreOptions"
              :key="option.key"
              type="button"
              class="score-btn"
              :class="[option.key, { active: currentScore === option.key }]"
              :disabled="completed"
              @click="applyScore(option.key)"
            >
              {{ option.label }}
            </button>
          </div>
          <label class="auto-toggle">
            <input v-model="autoAdvance" type="checkbox" />
            评分后自动进入下一张
          </label>
          <div class="next-row">
            <button
              type="button"
              class="btn btn-primary next-btn"
              :disabled="!currentScore || completed"
              @click="nextCard"
            >
              {{ index < cardList.length - 1 ? '下一张' : '完成测试' }}
            </button>
          </div>
        </div>

        <div class="side-block">
          <p class="side-label">进度</p>
          <div class="dots" aria-hidden="true">
            <span
              v-for="(_, dotIndex) in cardList"
              :key="dotIndex"
              class="dot"
              :class="[
                records[dotIndex] ?? '',
                { current: dotIndex === index && !completed }
              ]"
            />
          </div>
        </div>

        <div class="side-block examiner-ref">
          <p class="side-label">评估者参考</p>
          <p class="ref-line">目标词：<strong>{{ currentCard.name }}</strong></p>
          <p class="ref-line">语义提示：{{ currentCard.cue }}</p>
          <p class="ref-line">三选一：{{ currentCard.choices.join(' / ') }}</p>
          <p v-if="picked[index]" class="ref-line">受试者选择：{{ picked[index] }}</p>
        </div>

        <div class="side-tip">
          <strong>施测规则</strong>
          <p>
            每阶段限时 20 秒：自发命名超时 → 提示 A（语义提示）→ 再超时 → 提示 B（三选一辨认）→
            再超时停止并提示评分。受试者提前作答正确时，评分后立即进入下一张。
          </p>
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

type BntCard = {
  no: string
  name: string
  cue: string
  choices: string[]
  answer: string
}
type ScoreKey = 'correct' | 'prompted' | 'wrong' | 'na'

// 图卡顺序、提示语、三选一选项与正确项来自 H5-BNT 量表定义（真实图卡不入仓库）
const cardList: BntCard[] = [
  { no: '2', name: '树', cue: '植物', choices: ['桃花', '树', '烟花'], answer: '树' },
  { no: '3', name: '笔', cue: '用来书写', choices: ['吸管', '原珠笔', '笔'], answer: '笔' },
  { no: '6', name: '剪刀', cue: '工具', choices: ['剪刀', '钳', '匙羮'], answer: '剪刀' },
  { no: '8', name: '花', cue: '植物', choices: ['蔬菜', '草帽', '花'], answer: '花' },
  { no: '9', name: '锯子', cue: '木工器材', choices: ['机关枪', '锯子', '刀'], answer: '锯子' },
  { no: '12', name: '扫把', cue: '用来清洁', choices: ['拖布', '毛笔', '扫把'], answer: '扫把' },
  { no: '14', name: '冬菇', cue: '食物', choices: ['冬菇', '花菜', '雨伞'], answer: '冬菇' },
  { no: '15', name: '衣架', cue: '衣柜内有', choices: ['屋顶', '衣架', '勾'], answer: '衣架' },
  { no: '16', name: '轮椅', cue: '病人用', choices: ['大班椅', '手推车', '轮椅'], answer: '轮椅' },
  { no: '17', name: '骆驼', cue: '动物', choices: ['骆驼', '山', '牛'], answer: '骆驼' },
  { no: '21', name: '羽毛球拍', cue: '运动用品', choices: ['乒乓球拍', '羽毛球拍', '镜子'], answer: '羽毛球拍' },
  { no: '22', name: '蜗牛', cue: '动物', choices: ['蜗牛', '鱿鱼', '蚬xian'], answer: '蜗牛' },
  { no: '24', name: '海马', cue: '海洋生物', choices: ['勾', '鲍鱼', '海马'], answer: '海马' },
  { no: '25', name: '飞标', cue: '用来投掷', choices: ['标靶', '飞标', '火箭'], answer: '飞标' },
  { no: '30', name: '口琴', cue: '乐器', choices: ['口琴', '冷气机', '笛子'], answer: '口琴' },
  { no: '31', name: '犀牛', cue: '动物', choices: ['罐头刀', '河马', '犀牛'], answer: '犀牛' },
  { no: '33', name: '冰屋', cue: '用来居住', choices: ['冰屋', '草房', '坟墓'], answer: '冰屋' },
  { no: '36', name: '仙人掌', cue: '植物', choices: ['铁树', '仙人掌', '叉'], answer: '仙人掌' },
  { no: '37', name: '扶手电梯', cue: '上下用', choices: ['切片面包', '滑梯', '扶手电梯'], answer: '扶手电梯' },
  { no: '38', name: '竖琴', cue: '乐器', choices: ['竖琴', '落地灯', '钢琴'], answer: '竖琴' },
  { no: '42', name: '听诊器', cue: '医生用', choices: ['耳筒', '听诊器', '血压计'], answer: '听诊器' },
  { no: '43', name: '金字塔', cue: '在埃及找到', choices: ['粽子', '狮身人面像', '金字塔'], answer: '金字塔' },
  { no: '46', name: '漏斗', cue: '倒水', choices: ['漏斗', '雪糕筒', '泵'], answer: '漏斗' },
  { no: '47', name: '手风琴', cue: '乐器', choices: ['口琴', '手风琴', '百叶窗'], answer: '手风琴' },
  { no: '50', name: '圆规', cue: '绘画', choices: ['药棉钳', '尺子', '圆规'], answer: '圆规' },
  { no: '52', name: '三脚架', cue: '摄影用', choices: ['三脚架', '机械手臂', '画架'], answer: '三脚架' },
  { no: '54', name: '钳', cue: '用具', choices: ['锅铲', '钳', '独木舟'], answer: '钳' },
  { no: '57', name: '花棚', cue: '公园有', choices: ['棚架', '垃圾筒', '网'], answer: '棚架' },
  { no: '59', name: '量角器', cue: '文具', choices: ['磅称', '三角尺', '量角器'], answer: '量角器' },
  { no: '60', name: '算盘', cue: '计数用', choices: ['计算器', '算盘', '门帘'], answer: '算盘' }
]

const scoreOptions: { key: ScoreKey; label: string }[] = [
  { key: 'correct', label: '正确' },
  { key: 'prompted', label: '提示后正确' },
  { key: 'wrong', label: '错误' },
  { key: 'na', label: 'NA' }
]

const stageLabels = ['自发命名', '提示 A · 语义提示', '提示 B · 三选一', '计时结束']

const index = ref(0)
const stage = ref(0)
const completed = ref(false)
const autoAdvance = ref(true)
const fontSize = ref<'normal' | 'large'>('normal')
const message = ref('')
const records = ref<Record<number, ScoreKey>>({})
const picked = ref<Record<number, string>>({})

const currentCard = computed(() => cardList[index.value])
const currentScore = computed(() => records.value[index.value])
const stageLabel = computed(() => stageLabels[stage.value])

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

const onDone = ({ timedOut }: { elapsedSec: number; timedOut: boolean }) => {
  if (!timedOut || stage.value >= 3) return
  if (stage.value === 0) {
    stage.value = 1
    message.value = `图卡 ${currentCard.value.no}：20 秒未作答，已给出语义提示「${currentCard.value.cue}」`
  } else if (stage.value === 1) {
    stage.value = 2
    message.value = `图卡 ${currentCard.value.no}：仍未作答，进入三选一辨认`
  } else {
    stage.value = 3
    message.value = `图卡 ${currentCard.value.no}：三选一仍未作答，请评分`
  }
}

const giveHintEarly = () => {
  if (stage.value === 0) {
    stage.value = 1
    message.value = `图卡 ${currentCard.value.no}：已提前给出语义提示「${currentCard.value.cue}」`
  } else if (stage.value === 1) {
    stage.value = 2
    message.value = `图卡 ${currentCard.value.no}：已提前进入三选一辨认`
  }
}

const advance = async () => {
  if (index.value < cardList.length - 1) {
    index.value += 1
    stage.value = 0
    message.value = ''
    return
  }
  completed.value = true
  message.value = '全部图卡完成'
  await exitFullscreen()
}

const nextCard = () => {
  if (!currentScore.value) {
    message.value = '请先为当前图卡评分'
    return
  }
  void advance()
}

const pickChoice = (key: string, text: string) => {
  picked.value = { ...picked.value, [index.value]: key }
  message.value = `图卡 ${currentCard.value.no}：已记录受试者所选 ${key} · ${text}`
}

const applyScore = (key: ScoreKey) => {
  records.value = { ...records.value, [index.value]: key }
  if (autoAdvance.value) {
    void advance()
  } else {
    message.value = `图卡 ${currentCard.value.no} 已评分，点击「下一张」继续`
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
  grid-template-columns: minmax(0, 1fr) 320px;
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

.stage-stack {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 18px;
  width: 100%;
}

.cue-tag {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 99px;
  background: rgba(124, 201, 191, 0.16);
  color: #a9ded5;
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.cue-banner {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 14px 28px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid rgba(124, 201, 191, 0.25);
}

.cue-banner strong {
  color: #eaf6f3;
  font-family: var(--font-serif, serif);
  font-size: 2em;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.choice-row {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.choice-list {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
}

.choice {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.18);
  background: rgba(255, 255, 255, 0.05);
  color: #eaf6f3;
  font-family: var(--font-serif, serif);
  font-size: 1.25em;
  cursor: pointer;
}

.choice:hover {
  border-color: rgba(124, 201, 191, 0.5);
  background: rgba(255, 255, 255, 0.1);
}

.choice-key {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.12);
  font-family: var(--font-ui);
  font-size: 12px;
  font-weight: 700;
}

.choice.picked {
  border-color: rgba(124, 201, 191, 0.7);
  background: rgba(20, 149, 138, 0.22);
}

.ended-banner {
  padding: 10px 20px;
  border-radius: 10px;
  border: 1px solid rgba(245, 180, 80, 0.45);
  background: rgba(217, 119, 6, 0.16);
  color: #fbd9a5;
  font-size: 14px;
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
  gap: 18px;
  padding: 20px;
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  background: var(--paper);
  box-shadow: var(--shadow-sm);
}

.side-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.side-head .side-label {
  margin-bottom: 0;
}

.stage-badge {
  padding: 2px 8px;
  border-radius: 99px;
  background: var(--brand-50);
  color: var(--brand-700);
  font-size: 11px;
  font-weight: 600;
}

.side-label {
  margin-bottom: 10px;
  color: var(--ink-400);
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 0.12em;
}

.timer-ended {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 25px 12px;
  border-radius: 10px;
  background: #fdf4e3;
  border: 1px solid #f3dfb8;
  text-align: center;
}

.timer-ended strong {
  color: #9a5b07;
  font-size: 16px;
}

.timer-ended span {
  color: #8a6420;
  font-size: 12px;
  line-height: 1.6;
}

.tip-btn {
  width: 100%;
  margin-top: 12px;
  height: 34px;
  font-size: 13px;
}

.score-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.score-btn {
  height: 36px;
  border: 1px solid #c5cfcc;
  border-radius: 8px;
  background: #fff;
  color: #33413d;
  font-family: var(--font-ui);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease, color 0.15s ease;
}

.score-btn:hover:not(:disabled) {
  border-color: var(--brand-300);
  background: var(--brand-50);
}

.score-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.score-btn.correct.active {
  border-color: #14958a;
  background: rgba(20, 149, 138, 0.14);
  color: #0d4f48;
}

.score-btn.prompted.active {
  border-color: #d97706;
  background: #fdf4e3;
  color: #9a5b07;
}

.score-btn.wrong.active {
  border-color: #b42318;
  background: #fdeceb;
  color: #912018;
}

.score-btn.na.active {
  border-color: #6b7b78;
  background: #eef2f1;
  color: #3c4a47;
}

.auto-toggle {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-top: 10px;
  color: var(--ink-500);
  font-size: 12.5px;
  cursor: pointer;
}

.next-row {
  margin-top: 10px;
}

.next-btn {
  width: 100%;
  height: 38px;
}

.next-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.examiner-ref {
  padding: 12px;
  border-radius: 10px;
  background: #f6f8f7;
  border: 1px solid var(--line);
}

.examiner-ref .side-label {
  margin-bottom: 6px;
}

.ref-line {
  color: var(--ink-600);
  font-size: 12.5px;
  line-height: 1.8;
}

.ref-line strong {
  color: var(--ink-900);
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

.dot.correct {
  background: var(--brand-500);
}

.dot.prompted {
  background: #d97706;
}

.dot.wrong {
  background: #c0392b;
}

.dot.na {
  background: #9aa6a3;
}

.dot.current {
  box-shadow: 0 0 0 2px rgba(20, 149, 138, 0.22);
}

.side-tip {
  padding: 12px 14px;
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
  padding-top: 12px;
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
