<template>
  <div class="stats-page">
    <header class="page-head">
      <div>
        <p class="eyebrow">统一结果库</p>
        <h2>统计报表</h2>
        <p class="head-sub">按中心与日期汇总评估例数、字段完成率、均值极值与分段分布；支持导出与跨院合并</p>
      </div>
    </header>

    <section class="panel filter-panel">
      <div class="filter-row">
        <label class="filter-field">
          <span>中心</span>
          <select v-if="auth.isAdmin" v-model="filters.hospital" class="select filter-input">
            <option value="">全部中心</option>
            <option v-for="site in hospitalOptions" :key="site.siteCode" :value="site.siteCode">
              {{ site.siteName }}（{{ site.siteCode }}）
            </option>
          </select>
          <span v-else class="scope-chip">{{ auth.siteName || auth.siteCode || '本中心' }}</span>
        </label>
        <label class="filter-field">
          <span>开始日期</span>
          <input v-model="filters.dateFrom" class="input filter-input" type="date" />
        </label>
        <label class="filter-field">
          <span>结束日期</span>
          <input v-model="filters.dateTo" class="input filter-input" type="date" />
        </label>
        <div class="filter-actions">
          <button type="button" class="btn btn-primary" :disabled="loadingOverview" @click="loadOverview">
            {{ loadingOverview ? '查询中…' : '查 询' }}
          </button>
          <button type="button" class="btn btn-secondary" :disabled="loadingOverview" @click="resetFilters">
            重置
          </button>
        </div>
      </div>

      <div class="action-row">
        <button
          type="button"
          class="btn btn-secondary btn-sm"
          :disabled="exporting === 'unified'"
          @click="exportUnified"
        >
          {{ exporting === 'unified' ? '导出中…' : '导出统一结果库 CSV' }}
        </button>
        <button
          type="button"
          class="btn btn-secondary btn-sm"
          :disabled="exporting === 'fields'"
          @click="exportFields"
        >
          {{ exporting === 'fields' ? '导出中…' : '导出字段对照表' }}
        </button>
        <template v-if="auth.isAdmin">
          <button
            type="button"
            class="btn btn-primary btn-sm"
            :disabled="importing"
            @click="chooseImport"
          >
            {{ importing ? '导入中…' : '导入合并 CSV' }}
          </button>
          <input
            ref="fileInput"
            type="file"
            accept=".csv,text/csv"
            class="file-input"
            @change="onFileChange"
          />
        </template>
        <span class="action-hint">导出为 UTF-8 BOM CSV；评估者仅导出本中心数据，合并导入仅管理员可用</span>
      </div>

      <p v-if="actionError" class="alert alert-danger action-alert" role="alert">{{ actionError }}</p>
    </section>

    <section v-if="importResult || importError" class="panel import-panel">
      <h3 class="panel-title">合并导入结果</h3>
      <p v-if="importError" class="alert alert-danger" role="alert">{{ importError }}</p>
      <template v-if="importResult">
        <p class="alert" :class="importResult.conflicts.length ? 'alert-amber' : 'alert-success'" role="status">
          共导入 {{ importResult.totalResponses }} 条作答：新增 {{ importResult.inserted }}，更新
          {{ importResult.updated }}，未变化 {{ importResult.unchanged }}，冲突
          {{ importResult.conflicts.length }}，旧版本忽略 {{ importResult.stale.length }}。
        </p>
        <template v-if="importResult.conflicts.length">
          <h4 class="sub-title">版本冲突（同版本但内容不一致，保留本地，未覆盖）</h4>
          <div class="table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>中心</th>
                  <th>作答 ID</th>
                  <th>本地 revision</th>
                  <th>导入 revision</th>
                  <th>原因</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="item in importResult.conflicts" :key="`c-${item.hospitalId}-${item.responseId}`">
                  <td class="mono">{{ item.hospitalId }}</td>
                  <td class="mono">{{ item.responseId }}</td>
                  <td>{{ item.localRevision }}</td>
                  <td>{{ item.incomingRevision }}</td>
                  <td>{{ item.reason }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </template>
        <template v-if="importResult.stale.length">
          <h4 class="sub-title">旧版本忽略（本地 revision 更高）</h4>
          <div class="table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>中心</th>
                  <th>作答 ID</th>
                  <th>本地 revision</th>
                  <th>导入 revision</th>
                  <th>原因</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="item in importResult.stale" :key="`s-${item.hospitalId}-${item.responseId}`">
                  <td class="mono">{{ item.hospitalId }}</td>
                  <td class="mono">{{ item.responseId }}</td>
                  <td>{{ item.localRevision }}</td>
                  <td>{{ item.incomingRevision }}</td>
                  <td>{{ item.reason }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </template>
      </template>
    </section>

    <p v-if="overviewError" class="alert alert-danger" role="alert">{{ overviewError }}</p>

    <div class="stat-cards">
      <div class="stat-card">
        <span class="stat-label">评估例数</span>
        <strong>{{ totalResponses }}</strong>
        <span class="stat-sub">当前范围内全部量表作答</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">覆盖量表</span>
        <strong>{{ overview?.scales.length ?? 0 }}</strong>
        <span class="stat-sub">已有数据的量表</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">覆盖中心</span>
        <strong>{{ overview?.hospitals.length ?? 0 }}</strong>
        <span class="stat-sub">有作答数据的医院</span>
      </div>
    </div>

    <div class="overview-grid">
      <section class="panel">
        <h3 class="panel-title">按中心分布</h3>
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>中心名称</th>
                <th>中心编码</th>
                <th>评估例数</th>
                <th>受试者数</th>
              </tr>
            </thead>
            <tbody v-if="overview?.hospitals.length">
              <tr v-for="item in overview.hospitals" :key="item.hospitalId">
                <td>{{ item.siteName }}</td>
                <td class="mono">{{ item.hospitalId }}</td>
                <td>{{ item.responseCount }}</td>
                <td>{{ item.patientCount }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-if="!loadingOverview && !overview?.hospitals.length" class="empty-state">
          当前筛选范围内暂无中心数据
        </p>
      </section>

      <section class="panel">
        <h3 class="panel-title">按量表分布</h3>
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>量表</th>
                <th>编码</th>
                <th>评估例数</th>
                <th>受试者数</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody v-if="overview?.scales.length">
              <tr
                v-for="item in overview.scales"
                :key="item.scaleCode"
                :class="{ 'row-active': item.scaleCode === selectedScale }"
              >
                <td>{{ item.title }}</td>
                <td class="mono">{{ item.scaleCode }}</td>
                <td>{{ item.responseCount }}</td>
                <td>{{ item.patientCount }}</td>
                <td>
                  <button type="button" class="link-button" @click="selectScale(item.scaleCode)">
                    查看明细
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-if="loadingOverview" class="empty-state">正在加载统计概览…</p>
        <p v-else-if="overview && !overview.scales.length" class="empty-state">
          当前筛选范围内暂无量表数据
        </p>
      </section>
    </div>

    <section class="panel detail-panel">
      <div class="detail-head">
        <div>
          <p class="eyebrow">量表明细</p>
          <h3 class="detail-title">
            {{ detail?.title || '量表统计' }}
            <span v-if="detail" class="mono code-tag">{{ detail.scaleCode }}</span>
          </h3>
          <p v-if="detail" class="head-sub">
            评估 {{ detail.responseCount }} 例 · 受试者 {{ detail.patientCount }} 人 · 字段
            {{ detail.fields.length }} 项
          </p>
        </div>
        <div class="head-actions">
          <label class="detail-scale">
            <span>选择量表</span>
            <select
              class="select"
              :value="selectedScale"
              :disabled="!overview?.scales.length"
              @change="onScaleChange"
            >
              <option value="" disabled>请选择量表</option>
              <option
                v-for="scale in overview?.scales ?? []"
                :key="scale.scaleCode"
                :value="scale.scaleCode"
              >
                {{ scale.title }}（{{ scale.scaleCode }}）
              </option>
            </select>
          </label>
          <button
            type="button"
            class="btn btn-secondary btn-sm"
            :disabled="!selectedScale || exporting === 'detail'"
            @click="exportSelectedScale"
          >
            {{ exporting === 'detail' ? '导出中…' : '导出该量表 CSV' }}
          </button>
        </div>
      </div>

      <p v-if="detailError" class="alert alert-danger" role="alert">{{ detailError }}</p>

      <div v-if="detail" class="table-wrap">
        <table class="data-table stats-table">
          <thead>
            <tr>
              <th>字段</th>
              <th>用途</th>
              <th>类型</th>
              <th>必填</th>
              <th>已答 / 缺失</th>
              <th>完成率</th>
              <th>均值</th>
              <th>最小</th>
              <th>最大</th>
              <th>分段分布 / 选项计数</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="field in detail.fields" :key="field.fieldCode">
              <td>
                <div class="field-name">{{ field.label }}</div>
                <div class="mono muted">{{ field.fieldCode }}</div>
              </td>
              <td>{{ PURPOSE_LABELS[field.purpose] ?? field.purpose }}</td>
              <td>{{ VALUE_TYPE_LABELS[field.valueType] ?? field.valueType }}</td>
              <td>
                <span class="badge" :class="field.core ? 'badge-draft' : 'badge-idle'">
                  {{ field.core ? '核心' : '可选' }}
                </span>
              </td>
              <td>{{ field.answeredCount }} / {{ field.missingCount }}</td>
              <td>{{ formatRate(field.completionRate) }}</td>
              <td>{{ formatNumber(field.mean) }}</td>
              <td>{{ formatNumber(field.min) }}</td>
              <td>{{ formatNumber(field.max) }}</td>
              <td>
                <div v-if="field.distribution && field.distribution.length" class="dist-list">
                  <span
                    v-for="item in field.distribution"
                    :key="item.code"
                    class="dist-item"
                    :title="`${item.label}：${item.count}`"
                  >
                    <em>{{ item.label }}</em><b>{{ item.count }}</b>
                  </span>
                </div>
                <span v-else class="muted">—</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else-if="loadingDetail" class="empty-state">正在计算量表明细…</p>
      <p v-else-if="!selectedScale" class="empty-state">当前筛选范围内暂无可统计的量表</p>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { siteApi, unifiedApi } from '../services/endpoints'
import type {
  SiteOption,
  UnifiedMergeResult,
  UnifiedScaleStats,
  UnifiedStatsOverview
} from '../services/types'
import { useAuthStore } from '../stores/auth'
import { describeError } from '../utils/format'

const PURPOSE_LABELS: Record<string, string> = {
  response: '作答',
  derived: '派生',
  rating: '评定',
  clinical: '临床',
  diagnosis: '诊断',
  follow_up: '随访'
}

const VALUE_TYPE_LABELS: Record<string, string> = {
  number: '数值',
  duration: '时长(秒)',
  choice: '单选',
  choices: '多选',
  text: '文本',
  texts: '多行文本',
  date: '日期',
  time: '时间'
}

const auth = useAuthStore()

const hospitalOptions = ref<SiteOption[]>([])
const filters = reactive({ hospital: '', dateFrom: '', dateTo: '' })

const overview = ref<UnifiedStatsOverview | null>(null)
const loadingOverview = ref(false)
const overviewError = ref('')

const selectedScale = ref('')
const detail = ref<UnifiedScaleStats | null>(null)
const loadingDetail = ref(false)
const detailError = ref('')

const totalResponses = computed(() =>
  (overview.value?.scales ?? []).reduce((sum, item) => sum + item.responseCount, 0)
)

const scopeParams = () => ({
  hospital: auth.isAdmin ? filters.hospital || undefined : undefined,
  dateFrom: filters.dateFrom || undefined,
  dateTo: filters.dateTo || undefined
})

const loadDetail = async () => {
  const code = selectedScale.value
  if (!code) {
    detail.value = null
    return
  }
  loadingDetail.value = true
  detailError.value = ''
  try {
    const result = await unifiedApi.scaleStats({ scaleCode: code, ...scopeParams() })
    if (selectedScale.value === code) detail.value = result
  } catch (err) {
    if (selectedScale.value === code) {
      detailError.value = describeError(err, '加载量表明细失败')
      detail.value = null
    }
  } finally {
    loadingDetail.value = false
  }
}

const loadOverview = async () => {
  loadingOverview.value = true
  overviewError.value = ''
  detailError.value = ''
  try {
    const result = await unifiedApi.overview(scopeParams())
    overview.value = result
    const codes = result.scales.map((item) => item.scaleCode)
    if (!selectedScale.value || !codes.includes(selectedScale.value)) {
      selectedScale.value = codes[0] ?? ''
      detail.value = null
    }
    if (selectedScale.value) await loadDetail()
  } catch (err) {
    overviewError.value = describeError(err, '加载统计概览失败')
    overview.value = null
    detail.value = null
  } finally {
    loadingOverview.value = false
  }
}

const resetFilters = () => {
  filters.hospital = ''
  filters.dateFrom = ''
  filters.dateTo = ''
  void loadOverview()
}

const selectScale = (scaleCode: string) => {
  if (selectedScale.value === scaleCode) return
  selectedScale.value = scaleCode
  void loadDetail()
}

const onScaleChange = (event: Event) => {
  const target = event.target
  if (target instanceof HTMLSelectElement) {
    selectedScale.value = target.value
    void loadDetail()
  }
}

const formatRate = (rate: number | null): string => {
  if (rate == null) return '—'
  return `${(rate * 100).toFixed(1)}%`
}

const formatNumber = (value: number | null): string => {
  if (value == null) return '—'
  return Number.isInteger(value) ? String(value) : value.toFixed(2)
}

// ---------- 导出 ----------
const exporting = ref('')
const actionError = ref('')

const downloadBlob = (
  blob: Awaited<ReturnType<typeof unifiedApi.exportCsv>>,
  filename: string
) => {
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.URL.revokeObjectURL(url)
}

const exportUnified = async () => {
  if (exporting.value) return
  exporting.value = 'unified'
  actionError.value = ''
  try {
    const blob = await unifiedApi.exportCsv(scopeParams())
    downloadBlob(blob, 'unified-results.csv')
  } catch (err) {
    actionError.value = describeError(err, '导出统一结果库失败')
  } finally {
    exporting.value = ''
  }
}

const exportFields = async () => {
  if (exporting.value) return
  exporting.value = 'fields'
  actionError.value = ''
  try {
    const blob = await unifiedApi.exportFieldsCsv()
    downloadBlob(blob, 'unified-result-fields.csv')
  } catch (err) {
    actionError.value = describeError(err, '导出字段对照表失败')
  } finally {
    exporting.value = ''
  }
}

const exportSelectedScale = async () => {
  if (exporting.value || !selectedScale.value) return
  const code = selectedScale.value
  exporting.value = 'detail'
  actionError.value = ''
  try {
    const blob = await unifiedApi.exportCsv({ ...scopeParams(), scaleCode: code })
    downloadBlob(blob, `unified-results-${code}.csv`)
  } catch (err) {
    actionError.value = describeError(err, '导出该量表失败')
  } finally {
    exporting.value = ''
  }
}

// ---------- 合并导入（仅管理员） ----------
const fileInput = ref<HTMLInputElement | null>(null)
const importing = ref(false)
const importResult = ref<UnifiedMergeResult | null>(null)
const importError = ref('')

const chooseImport = () => {
  if (importing.value) return
  importError.value = ''
  fileInput.value?.click()
}

const onFileChange = async (event: Event) => {
  const target = event.target
  if (!(target instanceof HTMLInputElement)) return
  const file = target.files?.[0]
  target.value = ''
  if (!file) return
  importing.value = true
  importError.value = ''
  importResult.value = null
  try {
    importResult.value = await unifiedApi.importCsv(file)
    await loadOverview()
  } catch (err) {
    importError.value = describeError(err, '导入合并失败，请检查文件格式')
  } finally {
    importing.value = false
  }
}

onMounted(async () => {
  if (auth.isAdmin) {
    try {
      hospitalOptions.value = await siteApi.list()
    } catch {
      hospitalOptions.value = []
    }
  }
  await loadOverview()
})
</script>

<style scoped>
.filter-panel {
  margin-bottom: 18px;
}

.filter-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 14px 16px;
}

.filter-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 170px;
}

.filter-field > span:first-child {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink-700);
}

.filter-input {
  width: 190px;
}

.scope-chip {
  display: inline-flex;
  align-items: center;
  height: 38px;
  padding: 0 12px;
  border: 1px solid var(--brand-100);
  border-radius: 8px;
  background: var(--brand-50);
  color: var(--brand-800);
  font-size: 13.5px;
  font-weight: 600;
  white-space: nowrap;
}

.filter-actions {
  display: flex;
  gap: 8px;
  margin-left: auto;
}

.action-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
}

.action-hint {
  margin-left: auto;
  color: var(--ink-400);
  font-size: 12px;
}

.action-alert {
  margin-top: 12px;
}

.file-input {
  display: none;
}

.btn-sm {
  height: 32px;
  padding: 0 12px;
  font-size: 12.5px;
}

.import-panel {
  margin-bottom: 18px;
}

.sub-title {
  margin: 14px 0 8px;
  font-size: 13.5px;
  color: var(--ink-700);
}

.stat-cards {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 18px;
}

.stat-card {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 16px 18px;
  background: var(--paper);
  border: 1px solid #e3e9e6;
  border-radius: 14px;
  box-shadow: var(--shadow-sm);
}

.stat-label {
  color: var(--ink-500);
  font-size: 12.5px;
  font-weight: 600;
}

.stat-card strong {
  font-size: 28px;
  line-height: 1.25;
  color: var(--brand-800);
}

.stat-sub {
  color: var(--ink-400);
  font-size: 12px;
}

.overview-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.25fr);
  gap: 18px;
  margin-bottom: 18px;
  align-items: start;
}

.table-wrap {
  overflow-x: auto;
}

.mono {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12px;
  color: var(--ink-500);
}

.muted {
  color: var(--ink-400);
}

.row-active td {
  background: var(--brand-50);
}

.link-button {
  padding: 0;
  border: none;
  background: none;
  color: var(--brand-700);
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
}

.link-button:hover {
  text-decoration: underline;
}

.detail-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 18px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.detail-title {
  margin-top: 4px;
  font-size: 18px;
  color: var(--ink-900);
}

.code-tag {
  margin-left: 6px;
  font-size: 12px;
  font-weight: 500;
}

.detail-scale {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 230px;
}

.detail-scale span {
  font-size: 12px;
  font-weight: 600;
  color: var(--ink-500);
}

.stats-table th {
  white-space: nowrap;
}

.stats-table td {
  vertical-align: top;
}

.stats-table td:nth-child(2),
.stats-table td:nth-child(3),
.stats-table td:nth-child(5),
.stats-table td:nth-child(6),
.stats-table td:nth-child(7),
.stats-table td:nth-child(8),
.stats-table td:nth-child(9) {
  white-space: nowrap;
}

.stats-table td:nth-child(4) .badge {
  white-space: nowrap;
}

.field-name {
  font-weight: 600;
  color: var(--ink-900);
  font-size: 13px;
  max-width: 240px;
}

.dist-list {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  min-width: 220px;
  max-width: 420px;
}

.dist-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 200px;
  padding: 2px 7px;
  border: 1px solid var(--line);
  border-radius: 6px;
  background: #fafcfb;
  font-size: 11.5px;
  color: var(--ink-500);
}

.dist-item em {
  font-style: normal;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dist-item b {
  color: var(--ink-900);
  font-weight: 650;
}

@media (max-width: 980px) {
  .overview-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .stat-cards {
    grid-template-columns: minmax(0, 1fr);
  }

  .action-hint {
    margin-left: 0;
    width: 100%;
  }

  .detail-head {
    align-items: stretch;
  }

  .head-actions {
    flex-wrap: wrap;
    width: 100%;
  }

  .detail-scale {
    flex: 1 1 200px;
    min-width: 0;
  }
}
</style>
