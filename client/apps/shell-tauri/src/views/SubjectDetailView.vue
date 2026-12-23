<template>
  <div class="detail-page">
    <div class="back-row">
      <router-link to="/subjects" class="back-link">← 返回受试者列表</router-link>
    </div>

    <div v-if="pageError" class="alert alert-danger" role="alert">{{ pageError }}</div>
    <div v-else-if="loading" class="empty-state">正在加载受试者档案…</div>

    <template v-else-if="subject">
      <header class="info-head panel">
        <div class="info-main">
          <p class="eyebrow">受试者档案 · {{ subject.subjectNo }}</p>
          <div class="name-row">
            <h2 class="subject-name">
              {{ subject.name }}
              <span class="badge badge-idle">
                {{ subject.subjectStatus ? SUBJECT_STATUS_LABELS[subject.subjectStatus] ?? '—' : '—' }}
              </span>
            </h2>
            <button type="button" class="btn btn-secondary btn-sm" @click="openEdit">
              编辑个人信息
            </button>
          </div>
          <div class="info-chips">
            <span class="chip">{{ GENDER_LABELS[subject.gender] ?? '—' }}</span>
            <span class="chip">{{ subjectAge == null ? '年龄未知' : `${subjectAge} 岁` }}</span>
            <span class="chip">
              教育：{{ subject.eduLevel ? EDU_LABELS[subject.eduLevel] ?? '—' : '—'
              }}{{ subject.educationYears != null ? ` · ${subject.educationYears} 年` : '' }}
            </span>
            <span class="chip chip-muted">诊断代码 {{ subject.diagnosisCode ?? '—' }}</span>
            <span class="chip">所属中心：{{ siteText }}</span>
          </div>
        </div>
        <dl class="info-grid">
          <div>
            <dt>出生日期</dt>
            <dd>{{ formatDate(subject.birthDate) }}</dd>
          </div>
          <div>
            <dt>入组日期</dt>
            <dd>{{ formatDate(subject.enrollDate) }}</dd>
          </div>
          <div>
            <dt>联系电话</dt>
            <dd>{{ subject.phone || '—' }}</dd>
          </div>
          <div>
            <dt>证件号（脱敏）</dt>
            <dd>{{ subject.idCardNo || '—' }}</dd>
          </div>
          <div class="wide">
            <dt>备注</dt>
            <dd>{{ subject.remark || '—' }}</dd>
          </div>
        </dl>
      </header>

      <div class="detail-grid">
        <!-- 左列：访视时间线 + 知情者 -->
        <div class="col-left">
          <section class="panel">
            <div class="panel-head">
              <h3 class="panel-title">访视记录</h3>
              <button
                type="button"
                class="btn btn-secondary btn-sm"
                :disabled="showVisitForm"
                @click="openVisitForm"
              >
                + 新建访视
              </button>
            </div>

            <form v-if="showVisitForm" class="inline-form" @submit.prevent="submitVisit">
              <div class="form-grid">
                <label class="field">
                  <span class="field-label">访视类型<span class="req">*</span></span>
                  <select v-model.number="visitForm.visitType" class="select">
                    <option :value="1">基线访视</option>
                    <option :value="2">随访访视</option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">访视日期<span class="req">*</span></span>
                  <input v-model="visitForm.visitDate" class="input" type="date" />
                </label>
                <label v-if="visitForm.visitType === 2" class="field">
                  <span class="field-label">计划随访日期</span>
                  <input v-model="visitForm.plannedFollowupDate" class="input" type="date" />
                </label>
              </div>
              <p v-if="visitError" class="alert alert-danger form-alert">{{ visitError }}</p>
              <div class="form-actions">
                <button type="button" class="btn btn-ghost btn-sm" :disabled="visitSaving" @click="showVisitForm = false">
                  取消
                </button>
                <button type="submit" class="btn btn-primary btn-sm" :disabled="visitSaving">
                  {{ visitSaving ? '保存中…' : '保存访视' }}
                </button>
              </div>
            </form>

            <ul v-if="visits.length" class="timeline">
              <li v-for="visit in visits" :key="visit.id">
                <button
                  type="button"
                  class="timeline-item"
                  :class="{ active: visit.id === selectedVisitId }"
                  @click="selectedVisitId = visit.id"
                >
                  <span class="timeline-dot" :class="{ locked: visit.status === 3 }" />
                  <span class="timeline-body">
                    <span class="timeline-title">
                      第 {{ (visit.visitNo ?? 0) + 1 }} 次访视
                      <span class="timeline-type">{{ VISIT_TYPE_LABELS[visit.visitType] ?? '访视' }}</span>
                    </span>
                    <span class="timeline-meta">
                      {{ formatDate(visit.visitDate) }}
                      <template v-if="visit.ageAtVisit != null"> · {{ visit.ageAtVisit }} 岁</template>
                    </span>
                  </span>
                  <span v-if="visit.status === 3" class="badge badge-locked">已锁定</span>
                </button>
              </li>
            </ul>
            <p v-else class="empty-state">暂无访视记录，请先新建访视。</p>
          </section>

          <section class="panel">
            <div class="panel-head">
              <h3 class="panel-title">知情者</h3>
              <button
                type="button"
                class="btn btn-secondary btn-sm"
                :disabled="showInformantForm"
                @click="openInformantForm"
              >
                + 添加知情者
              </button>
            </div>

            <form v-if="showInformantForm" class="inline-form" @submit.prevent="submitInformant">
              <div class="form-grid">
                <label class="field">
                  <span class="field-label">姓名</span>
                  <input v-model.trim="informantForm.name" class="input" type="text" placeholder="选填" />
                </label>
                <label class="field">
                  <span class="field-label">与受试者关系<span class="req">*</span></span>
                  <select v-model="informantForm.relationCode" class="select">
                    <option v-for="(label, code) in RELATION_LABELS" :key="code" :value="code">
                      {{ label }}
                    </option>
                  </select>
                </label>
                <label class="check-field">
                  <input v-model="informantForm.liveTogether" type="checkbox" />
                  <span>与受试者同住</span>
                </label>
                <label class="check-field">
                  <input v-model="informantForm.isPrimary" type="checkbox" />
                  <span>主要知情者</span>
                </label>
              </div>
              <p v-if="informantError" class="alert alert-danger form-alert">{{ informantError }}</p>
              <div class="form-actions">
                <button
                  type="button"
                  class="btn btn-ghost btn-sm"
                  :disabled="informantSaving"
                  @click="showInformantForm = false"
                >
                  取消
                </button>
                <button type="submit" class="btn btn-primary btn-sm" :disabled="informantSaving">
                  {{ informantSaving ? '保存中…' : '保存知情者' }}
                </button>
              </div>
            </form>

            <ul v-if="informants.length" class="informant-list">
              <li v-for="person in informants" :key="person.informantId" class="informant-item">
                <div>
                  <strong>{{ person.name || '未填写姓名' }}</strong>
                  <span class="informant-sub">
                    {{ RELATION_LABELS[person.relationCode] ?? person.relationCode }}
                    <template v-if="person.liveTogether"> · 同住</template>
                  </span>
                </div>
                <span v-if="person.isPrimary" class="chip">主要知情者</span>
              </li>
            </ul>
            <p v-else class="empty-state">暂未登记知情者。</p>
          </section>
        </div>

        <!-- 右列：选中访视的量表 + 邀请码 -->
        <div class="col-right">
          <section v-if="selectedVisit" class="panel">
            <div class="visit-head">
              <div>
                <p class="eyebrow">访视详情</p>
                <h3 class="visit-title">
                  第 {{ (selectedVisit.visitNo ?? 0) + 1 }} 次访视 · {{ VISIT_TYPE_LABELS[selectedVisit.visitType] ?? '访视' }}
                </h3>
                <p class="visit-sub">
                  访视日期 {{ formatDate(selectedVisit.visitDate) }}
                  <template v-if="selectedVisit.ageAtVisit != null"> · 访视年龄 {{ selectedVisit.ageAtVisit }} 岁</template>
                  <template v-if="selectedVisit.plannedFollowupDate">
                    · 计划随访 {{ formatDate(selectedVisit.plannedFollowupDate) }}
                  </template>
                </p>
              </div>
              <div class="visit-side">
                <span class="badge" :class="isVisitLocked(selectedVisit) ? 'badge-locked' : 'badge-draft'">
                  {{ isVisitLocked(selectedVisit) ? '已锁定' : '进行中' }}
                </span>
                <template v-if="auth.isAdmin && !isVisitLocked(selectedVisit)">
                  <button
                    v-if="!confirmingLock"
                    type="button"
                    class="btn btn-secondary btn-sm"
                    @click="confirmingLock = true"
                  >
                    锁定访视
                  </button>
                  <span v-else class="lock-confirm">
                    <span>锁定后不可修改</span>
                    <button type="button" class="btn btn-primary btn-sm" :disabled="lockSaving" @click="lockVisit">
                      {{ lockSaving ? '锁定中…' : '确认锁定' }}
                    </button>
                    <button type="button" class="btn btn-ghost btn-sm" :disabled="lockSaving" @click="confirmingLock = false">
                      取消
                    </button>
                  </span>
                </template>
              </div>
            </div>
            <p v-if="lockError" class="alert alert-danger form-alert">{{ lockError }}</p>

          </section>

          <section
            v-if="selectedVisit"
            class="panel assessor-panel"
            :class="{ 'is-collapsed': !openPanels.assessor }"
          >
            <div class="panel-head assessment-head">
              <button
                type="button"
                class="panel-toggle"
                :aria-expanded="openPanels.assessor"
                @click="togglePanel('assessor')"
              >
                <span class="panel-chevron" aria-hidden="true" />
                <span class="panel-toggle-main">
                  <span class="panel-title">
                    评估者施测量表
                    <em class="panel-count">{{ assessorAssessments.length }} 份</em>
                  </span>
                  <span class="panel-hint">由医护直接施测/评定。按需勾选本次需要测试的量表，未勾选的不会出现在列表中。</span>
                </span>
              </button>
              <button
                type="button"
                class="btn btn-primary btn-sm"
                :disabled="isVisitLocked(selectedVisit)"
                @click="openScaleModal"
              >
                + 选择题测量表
              </button>
            </div>

            <div v-show="openPanels.assessor">
              <div v-if="assessmentsError" class="alert alert-danger">{{ assessmentsError }}</div>
              <div class="table-wrap">
                <table class="data-table">
                  <thead>
                    <tr>
                      <th>量表</th>
                      <th>状态</th>
                      <th>完成度</th>
                      <th>得分</th>
                      <th>操作</th>
                    </tr>
                  </thead>
                  <tbody v-if="assessorAssessments.length">
                    <tr v-for="item in assessorAssessments" :key="item.id">
                      <td>
                        <strong>{{ item.scaleName || item.scaleCode || '量表' }}</strong>
                        <span class="cell-sub">
                          {{ item.scaleCode }} · v{{ item.scaleVersion }} · {{ assessmentFilledByText(item) }}
                          <template v-if="item.raterName"> · 评估负责人 {{ item.raterName }}</template>
                        </span>
                      </td>
                      <td>
                        <span class="badge" :class="`badge-${assessmentStatus(item).tone}`">
                          {{ assessmentStatus(item).text }}
                        </span>
                      </td>
                      <td>{{ item.itemDoneCount ?? 0 }} / {{ item.itemTotalCount ?? 0 }}</td>
                      <td>
                        <span v-if="assessmentScoreText(item)">{{ assessmentScoreText(item) }}</span>
                        <span v-else class="cell-sub">—</span>
                      </td>
                      <td class="ops">
                        <router-link :to="`/assessments/${item.id}`" class="link">
                          {{ assessmentActionLabel(item) }}
                        </router-link>
                        <template v-if="!isVisitLocked(selectedVisit)">
                          <button
                            v-if="deletingAssessorId !== item.id"
                            type="button"
                            class="link-btn danger"
                            @click="deletingAssessorId = item.id"
                          >
                            删除
                          </button>
                          <button
                            v-else
                            type="button"
                            class="link-btn danger"
                            :disabled="deletingAssessor"
                            @click="deleteAssessorAssessment(item)"
                          >
                            {{ deletingAssessor ? '删除中…' : '确认删除' }}
                          </button>
                          <button
                            v-if="deletingAssessorId === item.id"
                            type="button"
                            class="link-btn"
                            :disabled="deletingAssessor"
                            @click="deletingAssessorId = ''"
                          >
                            取消
                          </button>
                        </template>
                      </td>
                    </tr>
                  </tbody>
                </table>
                <p v-if="assessmentsLoading" class="empty-state">正在加载量表…</p>
                <p v-else-if="!assessorAssessments.length" class="empty-state">
                  {{ isVisitLocked(selectedVisit) ? '该访视已锁定，未创建评估者施测量表。' : '尚未选择题测量表，点击「+ 选择题测量表」勾选需要施测的量表。' }}
                </p>
              </div>
            </div>
          </section>

          <section
            v-if="selectedVisit"
            class="panel invitee-panel"
            :class="{ 'is-collapsed': !openPanels.invitee }"
          >
            <div class="panel-head">
              <button
                type="button"
                class="panel-toggle"
                :aria-expanded="openPanels.invitee"
                @click="togglePanel('invitee')"
              >
                <span class="panel-chevron" aria-hidden="true" />
                <span class="panel-toggle-main">
                  <span class="panel-title">
                    受试者 / 知情者填写量表
                    <em class="panel-count">{{ inviteeAssessments.length }} 份</em>
                  </span>
                  <span class="panel-hint">由受试者本人或知情者凭邀请码填写，可在下方「邀请码」中生成。</span>
                </span>
              </button>
            </div>

            <div v-show="openPanels.invitee">
              <div class="table-wrap">
                <table class="data-table">
                  <thead>
                    <tr>
                      <th>量表</th>
                      <th>状态</th>
                      <th>完成度</th>
                      <th>得分</th>
                      <th>操作</th>
                    </tr>
                  </thead>
                  <tbody v-if="inviteeAssessments.length">
                    <tr v-for="item in inviteeAssessments" :key="item.id">
                      <td>
                        <strong>{{ item.scaleName || item.scaleCode || '量表' }}</strong>
                        <span class="cell-sub">
                          {{ item.scaleCode }} · v{{ item.scaleVersion }} · {{ assessmentFilledByText(item) }}
                          <template v-if="item.raterName"> · 评估负责人 {{ item.raterName }}</template>
                        </span>
                      </td>
                      <td>
                        <span class="badge" :class="`badge-${assessmentStatus(item).tone}`">
                          {{ assessmentStatus(item).text }}
                        </span>
                      </td>
                      <td>{{ item.itemDoneCount ?? 0 }} / {{ item.itemTotalCount ?? 0 }}</td>
                      <td>
                        <span v-if="assessmentScoreText(item)">{{ assessmentScoreText(item) }}</span>
                        <span v-else class="cell-sub">—</span>
                      </td>
                      <td>
                        <router-link :to="`/assessments/${item.id}`" class="link">
                          {{ assessmentActionLabel(item) }}
                        </router-link>
                      </td>
                    </tr>
                  </tbody>
                </table>
                <p v-if="assessmentsLoading" class="empty-state">正在加载量表…</p>
                <p v-else-if="!inviteeAssessments.length" class="empty-state">
                  {{ isVisitLocked(selectedVisit) ? '该访视已锁定，未创建受试者/知情者量表。' : '暂无受试者/知情者填写量表，请在下方生成邀请码后由受邀者填写。' }}
                </p>
              </div>
            </div>
          </section>

          <section v-if="selectedVisit" class="panel">
            <div class="panel-head">
              <h3 class="panel-title">邀请码</h3>
              <span class="panel-hint">受邀者在登录页点「输入邀请码」凭码作答，无需账号</span>
            </div>
            <p class="panel-hint invite-note">
              邀请码仅用于受试者本人自评、知情者填写的量表；评估者施测/评定量表（如 MMSE、MoCA、AVLT 等）请在「评估者施测量表」中点「+ 选择题测量表」按需创建。
            </p>

            <form class="invite-form" @submit.prevent="generateInvite">
              <div class="form-grid">
                <label class="field">
                  <span class="field-label">填写者类型</span>
                  <select v-model.number="inviteForm.fillerType" class="select">
                    <option :value="1">受试者本人</option>
                    <option :value="2">知情者</option>
                  </select>
                </label>
                <label class="field">
                  <span class="field-label">有效期</span>
                  <select v-model.number="inviteForm.expireHours" class="select">
                    <option :value="2">2 小时</option>
                    <option :value="24">24 小时</option>
                    <option :value="72">72 小时</option>
                  </select>
                </label>
                <label v-if="inviteForm.fillerType === 2 && informants.length" class="field span-2">
                  <span class="field-label">绑定知情者</span>
                  <select v-model="inviteForm.informantId" class="select">
                    <option value="">不绑定</option>
                    <option v-for="person in informants" :key="person.informantId" :value="person.informantId">
                      {{ person.name || '未填写姓名' }}（{{ RELATION_LABELS[person.relationCode] ?? person.relationCode }}）
                    </option>
                  </select>
                </label>
                <div class="field span-2">
                  <span class="field-label">允许填写的量表<span class="req">*</span></span>
                  <p v-if="inviteScales.length" class="panel-hint">
                    仅列出受试者自评、知情者填写的量表；每种量表每次访视只保留一份，本访视已填写或填写中的量表置灰不可选。与所选填写者类型一致的量表已默认勾选（高亮项），可按需勾选或取消。
                  </p>
                  <div v-if="inviteScales.length" class="scale-group-list">
                    <div v-for="group in inviteScaleGroups" :key="group.filler" class="scale-group">
                      <p class="scale-group-label">
                        {{ group.label }} <em>{{ group.scales.length }} 份</em>
                      </p>
                      <div class="scale-checks">
                        <label
                          v-for="scale in group.scales"
                          :key="scale.scaleCode"
                          class="scale-check"
                          :class="{
                            'is-default': isDefaultInviteScale(scale),
                            'is-used': isUsedInviteScale(scale)
                          }"
                        >
                          <input
                            v-model="inviteForm.allowed"
                            type="checkbox"
                            :value="scale.scaleCode"
                            :disabled="isUsedInviteScale(scale)"
                          />
                          <span>
                            {{ scale.scaleName }} <em>{{ scale.scaleCode }}</em>
                            <em class="filler-tag">{{ FILLER_ROLE_LABELS[group.filler] ?? '评估者施测' }}</em>
                            <em v-if="isUsedInviteScale(scale)" class="used-tag">
                              {{ inviteUsedLabel(scale) }}
                            </em>
                          </span>
                        </label>
                      </div>
                    </div>
                  </div>
                  <p v-else class="panel-hint">暂无量表定义。</p>
                  <p v-if="inviteScales.length && !hasAvailableInviteScale" class="panel-hint">
                    本访视的受试者 / 知情者量表均已创建或填写，无可再授权的量表。
                  </p>
                  <p v-else-if="inviteScales.length && !hasDefaultInviteScale" class="panel-hint">
                    当前量表库暂无{{ FILLER_TYPE_LABELS[inviteForm.fillerType] ?? '' }}默认量表，可手动勾选需要其填写的量表。
                  </p>
                </div>
              </div>
              <p v-if="inviteError" class="alert alert-danger form-alert">{{ inviteError }}</p>
              <div class="form-actions">
                <button
                  type="submit"
                  class="btn btn-primary btn-sm"
                  :disabled="inviteSaving || isVisitLocked(selectedVisit) || !hasAvailableInviteScale"
                >
                  {{ inviteSaving ? '生成中…' : '生成邀请码' }}
                </button>
                <span v-if="isVisitLocked(selectedVisit)" class="panel-hint">访视已锁定，不能生成</span>
              </div>
            </form>

            <div v-if="createdInvite" class="created-invite">
              <div>
                <p class="created-label">新邀请码（仅本次展示；请受邀者在登录页点「输入邀请码」后输入）</p>
                <strong class="created-code">{{ createdInvite.code }}</strong>
                <p class="created-exp">
                  仅限{{ createdInviteFillerText }}填写 · 有效期至
                  {{ formatDateTime(createdInvite.expiresAt) }}
                </p>
              </div>
              <button type="button" class="btn btn-secondary btn-sm" @click="copyCode('new', createdInvite.code)">
                {{ copiedKey === 'new' ? '已复制' : '复制邀请码' }}
              </button>
            </div>

            <div v-if="codesError" class="alert alert-danger">{{ codesError }}</div>
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>邀请码</th>
                    <th>填写者</th>
                    <th>评估者</th>
                    <th>量表</th>
                    <th>状态</th>
                    <th>有效期至</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody v-if="subjectInviteCodes.length">
                  <tr v-for="ic in subjectInviteCodes" :key="ic.id">
                    <td class="mono">{{ ic.code }}</td>
                    <td>
                      <template v-if="ic.fillerType === 1">
                        <strong>{{ FILLER_TYPE_LABELS[1] }} {{ subject.name }}</strong>
                        <span class="cell-sub">编号 {{ subject.subjectNo }}</span>
                      </template>
                      <template v-else-if="ic.fillerType === 2">
                        <strong>
                          {{ FILLER_TYPE_LABELS[2] }}
                          {{ informantNameOf(ic.informantId) }}
                        </strong>
                      </template>
                      <template v-else>
                        <strong>{{ FILLER_TYPE_LABELS[ic.fillerType] ?? '—' }}</strong>
                      </template>
                    </td>
                    <td>{{ ic.createdByName || '—' }}</td>
                    <td>{{ allowedScaleNames(ic.allowedSections) }}</td>
                    <td>
                      <span class="badge" :class="inviteBadgeClass(ic.status)">
                        {{ INVITE_STATUS_LABELS[ic.status] ?? '—' }}
                      </span>
                    </td>
                    <td>{{ formatDateTime(ic.expiresAt) }}</td>
                    <td class="ops">
                      <button
                        v-if="ic.status === 0 || ic.status === 1"
                        type="button"
                        class="link-btn"
                        @click="copyCode(ic.id, ic.code)"
                      >
                        {{ copiedKey === ic.id ? '已复制' : '复制' }}
                      </button>
                      <button
                        v-if="revokingId !== ic.id"
                        type="button"
                        class="link-btn danger"
                        @click="revokingId = ic.id"
                      >
                        删除
                      </button>
                      <button
                        v-else
                        type="button"
                        class="link-btn danger"
                        :disabled="revoking"
                        @click="revokeInvite(ic.id)"
                      >
                        {{ revoking ? '删除中…' : '确认删除' }}
                      </button>
                      <button
                        v-if="revokingId === ic.id"
                        type="button"
                        class="link-btn"
                        @click="revokingId = ''"
                      >
                        取消
                      </button>
                    </td>
                  </tr>
                </tbody>
              </table>
              <p v-if="!subjectInviteCodes.length" class="empty-state">暂无邀请码。</p>
            </div>
          </section>
        </div>
      </div>
    </template>

    <!-- 选择题测量表弹窗（评估者施测/混合多人，按需多选创建） -->
    <div v-if="showScaleModal" class="modal-backdrop" @click.self="showScaleModal = false">
      <div class="modal narrow" role="dialog" aria-modal="true" aria-labelledby="pick-scale-title">
        <div class="modal-head">
          <div>
            <p class="eyebrow">第 {{ selectedVisit ? (selectedVisit.visitNo ?? 0) + 1 : '—' }} 次访视 · 评估者施测</p>
            <h3 id="pick-scale-title" class="modal-title">选择需要施测的量表</h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="showScaleModal = false">×</button>
        </div>
        <p class="panel-hint modal-hint">
          仅列出评估者施测 / 混合多人的量表；每种量表每次访视只创建一份，本访视已创建的量表置灰不可选。
        </p>
        <p v-if="scaleError" class="alert alert-danger form-alert">{{ scaleError }}</p>
        <div v-if="assessorScales.length" class="scale-pick-groups">
          <div v-for="group in assessorGroups" :key="group.filler" class="scale-pick-group">
            <p class="scale-group-label">
              {{ group.label }} <em>{{ group.scales.length }} 份</em>
            </p>
            <div class="scale-checks">
              <label
                v-for="scale in group.scales"
                :key="scale.scaleCode"
                class="scale-check"
                :class="{ 'is-used': isUsedInviteScale(scale) }"
              >
                <input
                  v-model="selectedScaleCodes"
                  type="checkbox"
                  :value="scale.scaleCode"
                  :disabled="isUsedInviteScale(scale)"
                />
                <span>
                  {{ scale.scaleName }} <em>{{ scale.scaleCode }}</em>
                  <em class="filler-tag">{{ scale.itemCount }} 项</em>
                  <em v-if="isUsedInviteScale(scale)" class="used-tag">
                    {{ assessorUsedLabel(scale) }}
                  </em>
                </span>
              </label>
            </div>
          </div>
        </div>
        <p v-else class="empty-state">暂无评估者施测 / 混合多人的量表。</p>
        <p v-if="assessorScales.length && !hasAvailableAssessorScale" class="panel-hint modal-hint">
          本访视评估者施测量表均已创建，可在列表中查看或继续填写。
        </p>
        <div v-if="assessorScales.length" class="form-actions">
          <button type="button" class="btn btn-ghost btn-sm" :disabled="creatingAssessment" @click="showScaleModal = false">
            取消
          </button>
          <button
            type="button"
            class="btn btn-primary btn-sm"
            :disabled="creatingAssessment || !selectedScaleCodes.length"
            @click="createSelectedAssessments"
          >
            {{ creatingAssessment ? '创建中…' : `创建所选（${selectedScaleCodes.length}）` }}
          </button>
        </div>
      </div>
    </div>

    <!-- 编辑受试者个人信息弹窗 -->
    <div v-if="showEdit && subject" class="modal-backdrop" @click.self="closeEdit">
      <div class="modal" role="dialog" aria-modal="true" aria-labelledby="edit-subject-title">
        <div class="modal-head">
          <div>
            <p class="eyebrow">受试者档案 · {{ subject.subjectNo }}</p>
            <h3 id="edit-subject-title" class="modal-title">编辑个人信息</h3>
          </div>
          <button type="button" class="modal-close" aria-label="关闭" @click="closeEdit">×</button>
        </div>

        <form class="edit-form" @submit.prevent="submitEdit">
          <div class="form-grid">
            <label class="field">
              <span class="field-label">姓名<span class="req">*</span></span>
              <input v-model.trim="editForm.name" class="input" type="text" placeholder="受试者姓名" />
            </label>
            <label class="field">
              <span class="field-label">姓名拼音</span>
              <input v-model.trim="editForm.namePy" class="input" type="text" placeholder="选填，用于拼音检索" />
            </label>
            <label class="field">
              <span class="field-label">性别<span class="req">*</span></span>
              <select v-model.number="editForm.gender" class="select">
                <option :value="1">男</option>
                <option :value="2">女</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">出生日期</span>
              <input v-model="editForm.birthDate" class="input" type="date" />
            </label>
            <label class="field">
              <span class="field-label">手机号</span>
              <input v-model.trim="editForm.phone" class="input" type="tel" maxlength="11" placeholder="选填，11 位手机号" />
            </label>
            <label class="field">
              <span class="field-label">证件号</span>
              <input
                v-model.trim="editForm.idCardNo"
                class="input"
                type="text"
                maxlength="18"
                :placeholder="
                  subject.idCardNo
                    ? `当前 ${subject.idCardNo}，留空保持不变`
                    : '选填，保存时加密存储'
                "
              />
            </label>
            <label class="field">
              <span class="field-label">受教育年限</span>
              <input
                v-model="editForm.educationYears"
                class="input"
                type="number"
                min="0"
                max="30"
                step="1"
                placeholder="0–30"
              />
            </label>
            <label class="field">
              <span class="field-label">教育程度</span>
              <select v-model="editForm.eduLevel" class="select">
                <option value="">未填写</option>
                <option v-for="(label, code) in EDU_LABELS" :key="code" :value="Number(code)">{{ label }}</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">诊断代码</span>
              <input v-model="editForm.diagnosisCode" class="input" type="number" min="0" step="1" placeholder="选填" />
            </label>
            <label class="field">
              <span class="field-label">入组状态</span>
              <select v-model.number="editForm.subjectStatus" class="select">
                <option v-for="(label, code) in SUBJECT_STATUS_LABELS" :key="code" :value="Number(code)">{{ label }}</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">入组日期</span>
              <input v-model="editForm.enrollDate" class="input" type="date" />
            </label>
            <label class="field span-2">
              <span class="field-label">备注</span>
              <textarea v-model.trim="editForm.remark" class="textarea" rows="2" placeholder="选填" />
            </label>
          </div>

          <p v-if="editError" class="alert alert-danger form-alert" role="alert">{{ editError }}</p>

          <div class="modal-foot">
            <button type="button" class="btn btn-secondary" :disabled="editSaving" @click="closeEdit">
              取消
            </button>
            <button type="submit" class="btn btn-primary" :disabled="editSaving">
              {{ editSaving ? '保存中…' : '保存修改' }}
            </button>
          </div>
        </form>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  assessmentApi,
  informantApi,
  inviteApi,
  scaleApi,
  subjectApi,
  visitApi
} from '../services/endpoints'
import type {
  Assessment,
  Informant,
  InviteCodeInfo,
  InviteGenerateResult,
  ScaleSummary,
  Subject,
  SubjectPayload,
  Visit
} from '../services/types'
import { useAuthStore } from '../stores/auth'
import {
  assessmentStatus,
  calcAge,
  describeError,
  EDU_LABELS,
  FILLED_BY_ROLE_LABELS,
  FILLER_ROLE_LABELS,
  FILLER_TYPE_LABELS,
  formatDate,
  formatDateTime,
  GENDER_LABELS,
  INVITE_STATUS_LABELS,
  localDateTimeAfterHours,
  localToday,
  RELATION_LABELS,
  SUBJECT_STATUS_LABELS,
  VISIT_TYPE_LABELS
} from '../utils/format'

const route = useRoute()
const auth = useAuthStore()
const subjectId = computed(() => String(route.params.id))

const subject = ref<Subject | null>(null)
const visits = ref<Visit[]>([])
const informants = ref<Informant[]>([])
const scales = ref<ScaleSummary[]>([])
const selectedVisitId = ref('')
const assessments = ref<Assessment[]>([])
const subjectInviteCodes = ref<InviteCodeInfo[]>([])

const loading = ref(true)
const pageError = ref('')
const assessmentsLoading = ref(false)
const assessmentsError = ref('')
const codesError = ref('')

const selectedVisit = computed(
  () => visits.value.find((visit) => visit.id === selectedVisitId.value) ?? null
)

type PanelKey = 'assessor' | 'invitee'
const PANEL_STATE_KEY = 'adscale.ui.subject-panels'
const PANEL_STATE_TTL_MS = 2 * 60 * 60 * 1000

const readPanelState = (owner: string): Record<PanelKey, boolean> | null => {
  try {
    const raw = localStorage.getItem(PANEL_STATE_KEY)
    if (!raw) return null
    const data = JSON.parse(raw) as {
      owner?: unknown
      savedAt?: unknown
      open?: { assessor?: unknown; invitee?: unknown }
    } | null
    if (!data || data.owner !== owner || typeof data.savedAt !== 'number') return null
    if (Date.now() - data.savedAt >= PANEL_STATE_TTL_MS) {
      localStorage.removeItem(PANEL_STATE_KEY)
      return null
    }
    const { assessor, invitee } = data.open ?? {}
    if (typeof assessor !== 'boolean' || typeof invitee !== 'boolean') return null
    return { assessor, invitee }
  } catch {
    return null
  }
}

const openPanels = reactive<Record<PanelKey, boolean>>({ assessor: false, invitee: false })
const restoredPanels = readPanelState(auth.username)
if (restoredPanels) Object.assign(openPanels, restoredPanels)

// 展开状态随账号暂存，短时间退出再进入仍保持；超过有效期恢复默认收起
const persistPanelState = () => {
  if (!auth.username) return
  try {
    localStorage.setItem(
      PANEL_STATE_KEY,
      JSON.stringify({ owner: auth.username, savedAt: Date.now(), open: { ...openPanels } })
    )
  } catch {
    // 存储不可用时仅当前页面内生效
  }
}

const togglePanel = (panel: PanelKey) => {
  openPanels[panel] = !openPanels[panel]
  persistPanelState()
}
const subjectAge = computed(() =>
  subject.value ? calcAge(subject.value.birthDate, selectedVisit.value?.visitDate ?? null) : null
)

const siteText = computed(() => {
  const label = auth.siteLabel
  if (!label) return '—'
  return auth.siteCode ? `${label}（${auth.siteCode}）` : label
})

const isVisitLocked = (visit: Visit): boolean => visit.status === 3

const assessmentActionLabel = (item: Assessment): string => {
  const tone = assessmentStatus(item).tone
  if (tone === 'locked' || tone === 'done') return '查看'
  if (tone === 'draft') return '继续'
  return '录入'
}

const assessmentScoreText = (item: Assessment): string => {
  if ((item.status ?? 0) < 2) return ''
  if (item.calcStatus === 1 && item.totalScore != null) return String(item.totalScore)
  if (item.calcStatus === 3) return '计分失败'
  return ''
}

const assessmentFilledByText = (item: Assessment): string =>
  FILLED_BY_ROLE_LABELS[item.filledByRole ?? 3] ?? '评估者录入'

const scaleFiller = (scale: ScaleSummary): number => {
  const filler = scale.filler ?? 3
  return filler >= 1 && filler <= 4 ? filler : 3
}

type ScaleGroup = { filler: number; label: string; scales: ScaleSummary[] }

const groupScalesByFiller = (list: ScaleSummary[]): ScaleGroup[] => {
  const groups: ScaleGroup[] = []
  for (const filler of [1, 2, 3, 4]) {
    const items = list.filter((scale) => scaleFiller(scale) === filler)
    if (items.length) groups.push({ filler, label: FILLER_ROLE_LABELS[filler] ?? '其他', scales: items })
  }
  return groups
}

/** 邀请码只用于受试者自评（filler=1）与知情者填写（filler=2）量表；评估者施测/混合填写量表由评估者直接录入。 */
const isInviteFiller = (filler: number): boolean => filler === 1 || filler === 2

const usedScaleCodes = computed(() => new Set(assessments.value.map((item) => item.scaleCode)))

const inviteScales = computed(() =>
  scales.value.filter((scale) => isInviteFiller(scaleFiller(scale)))
)

const isUsedInviteScale = (scale: ScaleSummary): boolean =>
  usedScaleCodes.value.has(scale.scaleCode)

const inviteUsedLabel = (scale: ScaleSummary): string => {
  const item = assessments.value.find((entry) => entry.scaleCode === scale.scaleCode)
  if (!item) return ''
  return (item.status ?? 0) === 0 ? '填写中' : '已填写'
}

const hasAvailableInviteScale = computed(() =>
  inviteScales.value.some((scale) => !isUsedInviteScale(scale))
)

const isDefaultInviteScale = (scale: ScaleSummary): boolean =>
  scaleFiller(scale) === inviteForm.fillerType && !isUsedInviteScale(scale)

const hasDefaultInviteScale = computed(() =>
  inviteScales.value.some((scale) => isDefaultInviteScale(scale))
)

const defaultInviteCodes = (fillerType: number): string[] =>
  inviteScales.value
    .filter((scale) => scaleFiller(scale) === fillerType && !isUsedInviteScale(scale))
    .map((scale) => scale.scaleCode)

const resetInviteAllowed = () => {
  inviteForm.allowed = defaultInviteCodes(inviteForm.fillerType)
}

const inviteScaleGroups = computed(() => groupScalesByFiller(inviteScales.value))

const loadAssessments = async () => {
  const visitId = selectedVisitId.value
  assessmentsError.value = ''
  if (!visitId) {
    assessments.value = []
    return
  }
  assessmentsLoading.value = true
  try {
    const list = await assessmentApi.list(visitId)
    if (visitId === selectedVisitId.value) assessments.value = list
  } catch (err) {
    if (visitId === selectedVisitId.value) {
      assessmentsError.value = describeError(err, '加载量表列表失败')
      assessments.value = []
    }
  } finally {
    if (visitId === selectedVisitId.value) assessmentsLoading.value = false
  }
}

const loadInviteCodes = async () => {
  codesError.value = ''
  try {
    subjectInviteCodes.value = await inviteApi.list(subjectId.value)
  } catch (err) {
    codesError.value = describeError(err, '加载邀请码失败')
  }
}

const loadAll = async () => {
  loading.value = true
  pageError.value = ''
  try {
    const [s, v, inf, sc] = await Promise.all([
      subjectApi.get(subjectId.value),
      visitApi.list(subjectId.value),
      informantApi.list(subjectId.value),
      scaleApi.list()
    ])
    subject.value = s
    visits.value = v
    informants.value = inf
    scales.value = sc
    if (!selectedVisitId.value || !v.some((visit) => visit.id === selectedVisitId.value)) {
      selectedVisitId.value = v.length ? v[v.length - 1].id : ''
    }
    await Promise.all([loadAssessments(), loadInviteCodes()])
    resetInviteAllowed()
  } catch (err) {
    pageError.value = describeError(err, '加载受试者详情失败')
  } finally {
    loading.value = false
  }
}

watch(selectedVisitId, () => {
  confirmingLock.value = false
  lockError.value = ''
  deletingAssessorId.value = ''
  void loadAssessments().then(() => resetInviteAllowed())
})

onMounted(() => {
  if (restoredPanels) persistPanelState()
  void loadAll()
})

// ---------- 新建访视 ----------
const showVisitForm = ref(false)
const visitSaving = ref(false)
const visitError = ref('')
const visitForm = reactive({
  visitType: 1,
  visitDate: localToday(),
  plannedFollowupDate: ''
})

const openVisitForm = () => {
  visitForm.visitType = visits.value.length ? 2 : 1
  visitForm.visitDate = localToday()
  visitForm.plannedFollowupDate = ''
  visitError.value = ''
  showVisitForm.value = true
}

const submitVisit = async () => {
  visitError.value = ''
  if (!visitForm.visitDate) {
    visitError.value = '请选择访视日期。'
    return
  }
  visitSaving.value = true
  try {
    const ageAtVisit = subject.value ? calcAge(subject.value.birthDate, visitForm.visitDate) : null
    const created = await visitApi.create(subjectId.value, {
      visitType: visitForm.visitType,
      visitDate: visitForm.visitDate,
      ageAtVisit,
      plannedFollowupDate:
        visitForm.visitType === 2 && visitForm.plannedFollowupDate
          ? visitForm.plannedFollowupDate
          : null
    })
    visits.value = await visitApi.list(subjectId.value)
    selectedVisitId.value = created.id
    showVisitForm.value = false
  } catch (err) {
    visitError.value = describeError(err, '新建访视失败')
  } finally {
    visitSaving.value = false
  }
}

// ---------- 锁定访视（仅 ADMIN） ----------
const confirmingLock = ref(false)
const lockSaving = ref(false)
const lockError = ref('')

const lockVisit = async () => {
  if (!selectedVisit.value) return
  lockError.value = ''
  lockSaving.value = true
  try {
    const updated = await visitApi.lock(selectedVisit.value.id)
    visits.value = visits.value.map((visit) => (visit.id === updated.id ? updated : visit))
    confirmingLock.value = false
    await loadAssessments()
  } catch (err) {
    lockError.value = describeError(err, '锁定访视失败')
  } finally {
    lockSaving.value = false
  }
}

// ---------- 编辑个人信息 ----------
const showEdit = ref(false)
const editSaving = ref(false)
const editError = ref('')

const editForm = reactive({
  name: '',
  namePy: '',
  gender: 1,
  birthDate: '',
  phone: '',
  idCardNo: '',
  educationYears: '' as string | number,
  eduLevel: '' as '' | number,
  diagnosisCode: '' as string | number,
  subjectStatus: 1,
  enrollDate: '',
  remark: ''
})

const openEdit = () => {
  const s = subject.value
  if (!s) return
  editForm.name = s.name ?? ''
  editForm.namePy = s.namePy ?? ''
  editForm.gender = s.gender ?? 1
  editForm.birthDate = s.birthDate ?? ''
  editForm.phone = s.phone ?? ''
  editForm.idCardNo = ''
  editForm.educationYears = s.educationYears ?? ''
  editForm.eduLevel = s.eduLevel ?? ''
  editForm.diagnosisCode = s.diagnosisCode ?? ''
  editForm.subjectStatus = s.subjectStatus ?? 1
  editForm.enrollDate = s.enrollDate ?? ''
  editForm.remark = s.remark ?? ''
  editError.value = ''
  showEdit.value = true
}

const closeEdit = () => {
  if (editSaving.value) return
  showEdit.value = false
}

const toOptionalNumber = (value: string | number): number | null => {
  if (value === '' || value === null || value === undefined) return null
  const num = Number(value)
  return Number.isNaN(num) ? null : num
}

const submitEdit = async () => {
  const current = subject.value
  if (!current) return
  editError.value = ''
  if (!editForm.name) {
    editError.value = '请填写受试者姓名。'
    return
  }
  if (editForm.gender !== 1 && editForm.gender !== 2) {
    editError.value = '请选择性别。'
    return
  }
  if (editForm.phone && !/^1\d{10}$/.test(editForm.phone)) {
    editError.value = '手机号应为 11 位数字。'
    return
  }
  if (editForm.idCardNo && !/^\d{17}[\dXx]$/.test(editForm.idCardNo)) {
    editError.value = '证件号应为 18 位（末位可为 X）。'
    return
  }
  const educationYears = toOptionalNumber(editForm.educationYears)
  if (educationYears != null && (educationYears < 0 || educationYears > 30)) {
    editError.value = '受教育年限应在 0–30 之间。'
    return
  }
  const payload: SubjectPayload = {
    name: editForm.name,
    namePy: editForm.namePy || null,
    gender: editForm.gender,
    birthDate: editForm.birthDate || null,
    idCardNo: editForm.idCardNo || current.idCardNo || null,
    phone: editForm.phone || null,
    phone2: current.phone2 ?? null,
    wechat: current.wechat ?? null,
    educationYears,
    eduLevel: editForm.eduLevel === '' ? null : Number(editForm.eduLevel),
    occupation: current.occupation ?? null,
    workType: current.workType ?? null,
    maritalStatus: current.maritalStatus ?? null,
    address: current.address ?? null,
    heightCm: current.heightCm ?? null,
    weightKg: current.weightKg ?? null,
    caseSource: current.caseSource ?? null,
    diagnosisCode: toOptionalNumber(editForm.diagnosisCode),
    subjectStatus: editForm.subjectStatus,
    enrollDate: editForm.enrollDate || null,
    remark: editForm.remark || null
  }
  editSaving.value = true
  try {
    subject.value = await subjectApi.update(subjectId.value, payload)
    showEdit.value = false
  } catch (err) {
    editError.value = describeError(err, '保存受试者信息失败，请稍后重试')
  } finally {
    editSaving.value = false
  }
}

// ---------- 评估者施测量表（独立区域，按需多选创建） ----------
const assessorAssessments = computed(() =>
  assessments.value.filter((item) => (item.filledByRole ?? 3) === 3)
)
const inviteeAssessments = computed(() =>
  assessments.value.filter(
    (item) => (item.filledByRole === 1 || item.filledByRole === 2) && (item.status ?? 0) >= 1
  )
)
const deletingAssessorId = ref('')
const deletingAssessor = ref(false)

const deleteAssessorAssessment = async (item: Assessment) => {
  if (deletingAssessor.value) return
  deletingAssessor.value = true
  assessmentsError.value = ''
  try {
    await assessmentApi.remove(item.id)
    deletingAssessorId.value = ''
    await loadAssessments()
    resetInviteAllowed()
  } catch (err) {
    assessmentsError.value = describeError(err, '删除量表失败')
  } finally {
    deletingAssessor.value = false
  }
}

const showScaleModal = ref(false)
const creatingAssessment = ref(false)
const scaleError = ref('')
const selectedScaleCodes = ref<string[]>([])

const isAssessorFiller = (filler: number): boolean => filler === 3 || filler === 4

const assessorScales = computed(() =>
  scales.value.filter((scale) => isAssessorFiller(scaleFiller(scale)))
)

const assessorGroups = computed(() => groupScalesByFiller(assessorScales.value))

const hasAvailableAssessorScale = computed(() =>
  assessorScales.value.some((scale) => !isUsedInviteScale(scale))
)

const assessorUsedLabel = (scale: ScaleSummary): string => {
  const item = assessments.value.find((entry) => entry.scaleCode === scale.scaleCode)
  if (!item) return ''
  const status = item.status ?? 0
  if (status >= 2) return '已完成'
  if (status === 1) return '待评估'
  return '草稿'
}

const openScaleModal = () => {
  scaleError.value = ''
  selectedScaleCodes.value = []
  showScaleModal.value = true
}

const createSelectedAssessments = async () => {
  if (!selectedVisit.value || !selectedScaleCodes.value.length) return
  creatingAssessment.value = true
  scaleError.value = ''
  const failures: string[] = []
  try {
    for (const code of selectedScaleCodes.value) {
      const scale = scales.value.find((entry) => entry.scaleCode === code)
      if (!scale) continue
      try {
        await assessmentApi.create(selectedVisit.value.id, {
          scaleCode: scale.scaleCode,
          scaleVersion: scale.scaleVersion
        })
      } catch (err) {
        failures.push(`${scale.scaleName || code}：${describeError(err, '创建失败')}`)
      }
    }
    await loadAssessments()
    if (failures.length) {
      scaleError.value = failures.join('；')
      selectedScaleCodes.value = selectedScaleCodes.value.filter((code) =>
        assessorScales.value.some(
          (scale) => scale.scaleCode === code && !isUsedInviteScale(scale)
        )
      )
    } else {
      showScaleModal.value = false
    }
  } finally {
    creatingAssessment.value = false
  }
}

// ---------- 知情者 ----------
const showInformantForm = ref(false)
const informantSaving = ref(false)
const informantError = ref('')
const informantForm = reactive({
  name: '',
  relationCode: '1',
  liveTogether: false,
  isPrimary: false
})

const openInformantForm = () => {
  informantForm.name = ''
  informantForm.relationCode = '1'
  informantForm.liveTogether = false
  informantForm.isPrimary = false
  informantError.value = ''
  showInformantForm.value = true
}

const submitInformant = async () => {
  informantError.value = ''
  if (!informantForm.relationCode) {
    informantError.value = '请选择与受试者的关系。'
    return
  }
  informantSaving.value = true
  try {
    // 后端 phoneCipher 尚未实现加密，界面暂不采集知情者电话，避免明文入库
    await informantApi.create(subjectId.value, {
      name: informantForm.name || null,
      relationCode: informantForm.relationCode,
      liveTogether: informantForm.liveTogether,
      isPrimary: informantForm.isPrimary
    })
    informants.value = await informantApi.list(subjectId.value)
    showInformantForm.value = false
  } catch (err) {
    informantError.value = describeError(err, '保存知情者失败')
  } finally {
    informantSaving.value = false
  }
}

// ---------- 邀请码 ----------
const inviteSaving = ref(false)
const inviteError = ref('')
const createdInvite = ref<InviteGenerateResult | null>(null)
const createdInviteFillerType = ref(1)
const createdInviteFillerText = computed(() => {
  const type = createdInviteFillerType.value
  if (type === 1) {
    const name = subject.value?.name ?? ''
    const no = subject.value?.subjectNo ?? ''
    return `受试者 ${name}（编号 ${no}）`
  }
  if (type === 2) return '知情者'
  return FILLER_TYPE_LABELS[type] ?? '受邀者'
})
const inviteForm = reactive({
  fillerType: 1,
  expireHours: 24,
  informantId: '',
  allowed: [] as string[]
})
const copiedKey = ref('')
const revokingId = ref('')
watch(
  () => inviteForm.fillerType,
  () => {
    resetInviteAllowed()
    inviteError.value = ''
  }
)
const revoking = ref(false)
let copyTimer: ReturnType<typeof setTimeout> | undefined

const fallbackCopy = (text: string): boolean => {
  const ta = document.createElement('textarea')
  ta.value = text
  ta.setAttribute('readonly', '')
  ta.style.position = 'fixed'
  ta.style.top = '-9999px'
  ta.style.opacity = '0'
  document.body.appendChild(ta)
  ta.select()
  let ok = false
  try {
    ok = document.execCommand('copy')
  } catch {
    ok = false
  }
  document.body.removeChild(ta)
  return ok
}

const copyCode = async (key: string, code: string) => {
  let ok = false
  if (navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(code)
      ok = true
    } catch {
      ok = false
    }
  }
  if (!ok) ok = fallbackCopy(code)
  if (!ok) {
    copiedKey.value = ''
    inviteError.value = '浏览器未允许自动复制，请长按或手动选中邀请码复制。'
    return
  }
  copiedKey.value = key
  if (copyTimer) clearTimeout(copyTimer)
  copyTimer = setTimeout(() => {
    copiedKey.value = ''
  }, 2000)
}

const generateInvite = async () => {
  inviteError.value = ''
  if (!selectedVisit.value) return
  if (isVisitLocked(selectedVisit.value)) {
    inviteError.value = '访视已锁定，不能生成邀请码。'
    return
  }
  if (!inviteForm.allowed.length) {
    inviteError.value = '请至少选择一项允许填写的量表。'
    return
  }
  inviteSaving.value = true
  try {
    const result = await inviteApi.generate({
      subjectId: subjectId.value,
      visitId: selectedVisit.value.id,
      informantId:
        inviteForm.fillerType === 2 && inviteForm.informantId ? inviteForm.informantId : null,
      allowedSections: [...inviteForm.allowed],
      fillerType: inviteForm.fillerType,
      expiresAt: localDateTimeAfterHours(inviteForm.expireHours)
    })
    createdInvite.value = result
    createdInviteFillerType.value = inviteForm.fillerType
    await loadInviteCodes()
  } catch (err) {
    inviteError.value = describeError(err, '生成邀请码失败')
  } finally {
    inviteSaving.value = false
  }
}

const revokeInvite = async (id: string) => {
  revoking.value = true
  codesError.value = ''
  try {
    await inviteApi.remove(id)
    revokingId.value = ''
    await Promise.all([loadInviteCodes(), loadAssessments()])
    resetInviteAllowed()
  } catch (err) {
    codesError.value = describeError(err, '删除邀请码失败')
  } finally {
    revoking.value = false
  }
}

const parseAllowed = (raw: string): string[] => {
  try {
    const parsed: unknown = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed.map((entry) => String(entry)) : []
  } catch {
    return []
  }
}

const allowedScaleNames = (raw: string): string => {
  const codes = parseAllowed(raw)
  if (!codes.length) return '—'
  return codes
    .map((code) => scales.value.find((scale) => scale.scaleCode === code)?.scaleName ?? code)
    .join('、')
}

const informantNameOf = (informantId?: string | null): string => {
  if (!informantId) return ''
  const person = informants.value.find((entry) => entry.informantId === informantId)
  if (!person?.name) return ''
  const relation = RELATION_LABELS[person.relationCode] ?? person.relationCode
  return relation ? `${person.name}（${relation}）` : person.name
}

const inviteBadgeClass = (status: number): string => {
  if (status === 2) return 'badge-done'
  if (status === 1) return 'badge-draft'
  if (status === 0) return 'badge-idle'
  return 'badge-locked'
}
</script>

<style scoped>
.back-row {
  margin-bottom: 14px;
}

.back-link {
  color: var(--ink-500);
  font-size: 13px;
  font-weight: 600;
}

.back-link:hover {
  color: var(--brand-700);
}

.info-head {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.1fr);
  gap: 22px;
  margin-bottom: 18px;
}

.info-main .eyebrow {
  color: var(--brand-700);
}

.name-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 6px;
}

.subject-name {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 0;
  font-size: 25px;
  color: var(--ink-900);
}

.info-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.info-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 18px;
  margin: 0;
  padding-left: 22px;
  border-left: 1px solid var(--line);
}

.info-grid .wide {
  grid-column: 1 / -1;
}

.info-grid dt {
  color: var(--ink-400);
  font-size: 11.5px;
  letter-spacing: 0.04em;
}

.info-grid dd {
  margin: 2px 0 0;
  color: var(--ink-700);
  font-size: 13.5px;
  word-break: break-word;
}

.detail-grid {
  display: grid;
  grid-template-columns: minmax(300px, 0.82fr) minmax(0, 1.55fr);
  gap: 18px;
  align-items: start;
}

.col-left,
.col-right {
  display: flex;
  flex-direction: column;
  gap: 18px;
  min-width: 0;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.panel-head .panel-title {
  margin-bottom: 0;
}

.panel-toggle {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 0;
  border: 0;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.panel-toggle-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.panel-toggle .panel-title {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.panel-chevron {
  flex: none;
  width: 7px;
  height: 7px;
  margin-top: 8px;
  border-right: 2px solid var(--brand-700);
  border-bottom: 2px solid var(--brand-700);
  transform: rotate(-45deg);
  transition: transform 0.15s ease;
}

.panel-toggle[aria-expanded='true'] .panel-chevron {
  transform: rotate(45deg);
}

.panel-count {
  padding: 1px 8px;
  border: 1px solid var(--line);
  border-radius: 99px;
  background: var(--paper);
  color: var(--ink-500);
  font-family: var(--font-sans, system-ui, sans-serif);
  font-size: 11.5px;
  font-style: normal;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.panel.is-collapsed .panel-head {
  margin-bottom: 0;
}

.panel-toggle:hover .panel-title {
  color: var(--brand-700);
}

.panel-hint {
  color: var(--ink-400);
  font-size: 12px;
}

.btn-sm {
  height: 32px;
  padding: 0 12px;
  font-size: 12.5px;
}

.inline-form {
  margin-bottom: 14px;
  padding: 14px;
  border: 1px dashed var(--line-strong);
  border-radius: 10px;
  background: #fafcfb;
}

.form-alert {
  margin-top: 12px;
}

.form-actions {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
}

/* 访视时间线 */
.timeline {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.timeline-item {
  display: flex;
  align-items: center;
  gap: 11px;
  width: 100%;
  padding: 10px 12px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: transparent;
  text-align: left;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.timeline-item:hover {
  background: var(--brand-50);
}

.timeline-item.active {
  border-color: var(--brand-300);
  background: var(--brand-50);
}

.timeline-dot {
  flex: none;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: var(--brand-500);
  box-shadow: 0 0 0 3px rgba(20, 149, 138, 0.15);
}

.timeline-dot.locked {
  background: #6b8198;
  box-shadow: 0 0 0 3px rgba(107, 129, 152, 0.16);
}

.timeline-body {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
  line-height: 1.4;
}

.timeline-title {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink-900);
}

.timeline-type {
  margin-left: 4px;
  color: var(--ink-500);
  font-size: 12px;
  font-weight: 500;
}

.timeline-meta {
  color: var(--ink-400);
  font-size: 12px;
}

/* 知情者 */
.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  align-self: end;
  height: 38px;
  color: var(--ink-700);
  font-size: 13px;
  cursor: pointer;
}

.check-field input {
  width: 15px;
  height: 15px;
  accent-color: var(--brand-600);
}

.informant-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.informant-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid #e7edeb;
  border-radius: 10px;
}

.informant-item strong {
  font-size: 13.5px;
}

.informant-sub {
  display: block;
  margin-top: 2px;
  color: var(--ink-500);
  font-size: 12px;
}

/* 访视详情 */
.visit-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--line);
}

.visit-title {
  margin-top: 5px;
  font-size: 18px;
  color: var(--ink-900);
}

.visit-sub {
  margin-top: 4px;
  color: var(--ink-500);
  font-size: 12.5px;
}

.visit-side {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.lock-confirm {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--danger);
  font-size: 12px;
  font-weight: 600;
}

.assessment-head {
  align-items: flex-start;
  margin-bottom: 10px;
}

.panel-head .panel-hint {
  margin-top: 3px;
  line-height: 1.5;
}

.modal-hint {
  margin-bottom: 12px;
  line-height: 1.5;
}

.cell-sub {
  display: block;
  margin-top: 2px;
  color: var(--ink-400);
  font-size: 12px;
}

.mono {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12.5px;
  color: var(--ink-700);
  user-select: all;
}

.table-wrap {
  overflow-x: auto;
}

/* 邀请码 */
.invite-note {
  margin-bottom: 12px;
  line-height: 1.5;
}

.invite-form {
  margin-bottom: 14px;
  padding: 14px;
  border: 1px solid #e7edeb;
  border-radius: 10px;
  background: #fafcfb;
}

.scale-group-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.scale-group-label {
  margin-bottom: 6px;
  color: var(--ink-700);
  font-size: 12px;
  font-weight: 700;
}

.scale-group-label em {
  margin-left: 4px;
  color: var(--ink-400);
  font-style: normal;
  font-weight: 500;
}

.scale-checks {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.scale-check {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 7px 11px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: #fff;
  font-size: 13px;
  cursor: pointer;
}

.scale-check input {
  width: 15px;
  height: 15px;
  accent-color: var(--brand-600);
}

.scale-check em {
  color: var(--ink-400);
  font-style: normal;
  font-size: 11.5px;
}

.scale-check.is-default {
  border-color: var(--brand-300);
  background: var(--brand-50);
}

.scale-check.is-used {
  border-color: #e0e6e4;
  background: #f3f5f4;
  color: var(--ink-400);
  cursor: not-allowed;
}

.scale-check.is-used input {
  cursor: not-allowed;
}

.scale-check .used-tag {
  margin-left: 4px;
  padding: 1px 6px;
  border-radius: 99px;
  background: #e9edec;
  color: var(--ink-500);
  font-size: 11px;
}

.scale-check .filler-tag {
  margin-left: 4px;
  padding: 1px 6px;
  border-radius: 99px;
  background: #eef6f4;
  color: var(--brand-800);
  font-size: 11px;
}

.created-invite {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 14px;
  padding: 14px 16px;
  border: 1px solid var(--brand-300);
  border-radius: 12px;
  background: linear-gradient(135deg, #eef9f6, #f7fbfa);
}

.created-label {
  color: var(--brand-800);
  font-size: 12px;
  font-weight: 600;
}

.created-code {
  display: block;
  margin-top: 4px;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 24px;
  letter-spacing: 0.16em;
  color: var(--brand-900);
  user-select: all;
}

.created-exp {
  margin-top: 4px;
  color: var(--ink-500);
  font-size: 12px;
}

.ops {
  white-space: nowrap;
}

.ops .link {
  margin-right: 10px;
}

.link-btn {
  padding: 0;
  margin-right: 10px;
  border: none;
  background: none;
  color: var(--brand-700);
  font-size: 13px;
  font-weight: 600;
}

.link-btn:hover {
  text-decoration: underline;
}

.link-btn.danger {
  color: var(--danger);
}

.link-btn:disabled {
  opacity: 0.55;
  text-decoration: none;
}

/* 选择量表弹窗 */
.scale-pick-groups {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: 56vh;
  overflow-y: auto;
}

.scale-pick-group .scale-group-label {
  margin-bottom: 8px;
}

@media (max-width: 1020px) {
  .info-head {
    grid-template-columns: 1fr;
  }
  .info-grid {
    padding-left: 0;
    padding-top: 16px;
    border-left: none;
    border-top: 1px solid var(--line);
  }
  .detail-grid {
    grid-template-columns: 1fr;
  }
  .panel-head {
    flex-wrap: wrap;
  }
  .panel-head .panel-title {
    white-space: normal;
  }
}
</style>
