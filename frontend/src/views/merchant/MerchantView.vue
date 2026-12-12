<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import {
  completeMerchantRegistration,
  getMerchantCertifications,
  getMerchantCertificationSummary,
  getMerchantReviewWorkbench,
  listMerchants,
  readMerchantCertificationFile,
} from '../../api/merchant.js'
import MerchantOnboardingGuide from '../../components/MerchantOnboardingGuide.vue'
import MerchantOnboardingWizard from '../../components/MerchantOnboardingWizard.vue'
import ReviewerWorkbenchPanel from '../../components/ReviewerWorkbenchPanel.vue'
import PageControls from '../../components/PageControls.vue'
import { authState, loadContext } from '../../stores/auth.js'
import {
  DECISION_LABELS,
  EFFECT_STATUS_LABELS,
  MATERIAL_LABELS,
  MERCHANT_TYPE_LABELS,
  PROCESS_STATUS_LABELS,
  REGISTRATION_STATUS_LABELS,
  STRUCTURED_FIELD_LABELS,
  submissionKinds,
} from '../../shared/certification.js'
import { errorText, formatDate } from '../../shared/view.js'

const isMerchant = computed(() => authState.context?.role === 'FOOD_MERCHANT')
const isReviewer = computed(() => authState.context?.role === 'PLATFORM_CERT_REVIEWER')
const isAdmin = computed(() => authState.context?.role === 'PLATFORM_ADMIN')
const canReadMerchants = computed(() => isMerchant.value || isReviewer.value || isAdmin.value)

const merchantRef = ref('')
const merchantList = ref([])
const merchantPage = ref({ pageNum: 1, pageSize: 10, total: 0, pages: 0 })
const listLoading = ref(false)
const listFilters = reactive({
  registrationStatusCode: '',
  processStatusCode: '',
  merchantTypeCode: '',
  sortBy: 'CREATED_DESC',
})

const status = ref(null)
const summary = ref(null)
const workbench = ref(null)
const activeStageEditor = ref('') // '' | 'subject' | 'qualification'
const completion = reactive({ expectedVersion: '', reasonSummary: '' })
const completedReg = ref(null)
const working = ref(false)
const error = ref(null)
const notice = ref('')

const canSubmitStage = (stageKey) => {
  if (!status.value) return false
  if (['IDENTITY_OWNERSHIP_DISPUTED', 'MERCHANT_TYPE_REVIEW_REQUIRED', 'NOT_ESTABLISHED']
    .includes(status.value.registrationStatusCode)) {
    return false
  }
  const current = status.value[stageKey]
  if (stageKey === 'qualification' && current?.subjectApplicabilityGateCode && current.subjectApplicabilityGateCode !== 'CLEAR') {
    return false
  }
  return submissionKinds(current).length > 0
}

function stageActionLabel(stageKey) {
  const current = status.value?.[stageKey]
  const name = stageKey === 'subject' ? '主体认证' : '经营资质'
  if (!current) return `补充提交${name}`
  if (current.processStatusCode === 'CORRECTION_REQUIRED') return `立即补正${name}`
  if (current.processStatusCode === 'CLOSED' && current.currentEffectStatusCode === 'APPROVED_VALID') {
    return `更新${name}证照`
  }
  return `重新提交${name}`
}

async function run(action) {
  working.value = true
  error.value = null
  notice.value = ''
  try {
    await action()
  } catch (caught) {
    error.value = caught
  } finally {
    working.value = false
  }
}

async function loadMerchantList(pageNum = 1) {
  if (!canReadMerchants.value) return
  listLoading.value = true
  error.value = null
  try {
    const result = await listMerchants({
      pageNum,
      pageSize: 10,
      ...(isMerchant.value ? {} : {
        registrationStatusCode: listFilters.registrationStatusCode,
        processStatusCode: listFilters.processStatusCode,
        merchantTypeCode: listFilters.merchantTypeCode,
        sortBy: listFilters.sortBy,
      }),
    })
    merchantList.value = result?.records || []
    merchantPage.value = result || { pageNum: 1, pageSize: 10, total: 0, pages: 0 }
  } catch (caught) {
    error.value = caught
    merchantList.value = []
  } finally {
    listLoading.value = false
  }
}

async function refreshMerchantOwnStatus() {
  let ownRef = authState.context?.merchantRef || merchantRef.value || merchantList.value[0]?.merchantRef || ''
  if (!ownRef) {
    status.value = null
    return
  }
  merchantRef.value = ownRef
  status.value = await getMerchantCertifications(ownRef)
  summary.value = null
}

async function openWorkbench(targetRef) {
  if (!targetRef) return
  merchantRef.value = targetRef
  workbench.value = null
  await run(async () => {
    const wb = await getMerchantReviewWorkbench(targetRef)
    workbench.value = wb
    completion.expectedVersion = wb.registrationVersion
  })
}

async function handleWorkbenchUpdated() {
  if (merchantRef.value) {
    try {
      workbench.value = await getMerchantReviewWorkbench(merchantRef.value)
      completion.expectedVersion = workbench.value.registrationVersion
    } catch (caught) {
      error.value = caught
    }
  }
  await loadMerchantList(merchantPage.value?.pageNum || 1)
}

async function handleOnboardingSubmitted(result) {
  activeStageEditor.value = ''
  merchantRef.value = result.merchantRef
  await run(async () => {
    await loadContext()
    await loadMerchantList(1)
    await refreshMerchantOwnStatus()
    notice.value = result.guidanceMessage || '入驻材料已提交，平台审核员将尽快核验。'
  })
}

async function completeRegistration() {
  completedReg.value = null
  await run(async () => {
    completedReg.value = await completeMerchantRegistration(merchantRef.value, {
      expectedVersion: Number(completion.expectedVersion),
      reasonSummary: completion.reasonSummary,
    })
    completion.reasonSummary = ''
    await loadMerchantList(merchantPage.value?.pageNum || 1)
    if (merchantRef.value) {
      workbench.value = await getMerchantReviewWorkbench(merchantRef.value)
      completion.expectedVersion = workbench.value.registrationVersion
    }
    notice.value = '平台管理员已完成商户注册治理确认。'
  })
}

async function loadSummary() {
  summary.value = null
  await run(async () => {
    summary.value = await getMerchantCertificationSummary(merchantRef.value)
  })
}

function fileExtension(mime) {
  if (mime === 'application/pdf') return '.pdf'
  if (mime === 'image/png') return '.png'
  if (mime === 'image/jpeg') return '.jpg'
  return ''
}

async function downloadOwnFile(file) {
  if (!status.value?.merchantRef || !file?.fileRef) return
  await run(async () => {
    const blob = await readMerchantCertificationFile(status.value.merchantRef, file.fileRef)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `${file.fileRef}${fileExtension(file.objectMime)}`
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
    notice.value = '已授权读取原件并留存访问审计。'
  })
}

async function initialize() {
  if (!canReadMerchants.value) return
  if (isReviewer.value) {
    listFilters.processStatusCode = 'IN_REVIEW'
    listFilters.sortBy = 'CREATED_ASC'
  } else if (isAdmin.value) {
    listFilters.sortBy = 'UPDATED_DESC'
  }
  await loadMerchantList(1)
  if (isMerchant.value) {
    await run(refreshMerchantOwnStatus)
  }
}

watch(() => authState.context?.merchantRef, async (ownRef) => {
  if (isMerchant.value && ownRef && ownRef !== merchantRef.value) {
    merchantRef.value = ownRef
    await run(refreshMerchantOwnStatus)
  }
})

onMounted(initialize)
</script>

<template>
  <div class="page-heading">
    <div>
      <span class="eyebrow">{{ isMerchant ? 'MERCHANT ONBOARDING' : isAdmin ? 'REGISTRATION GOVERNANCE' : 'CERTIFICATION WORKBENCH' }}</span>
      <h1>{{ isMerchant ? '商户一站式入驻与认证' : isAdmin ? '商户注册争议治理与核查' : '审核员高效审单台' }}</h1>
      <p v-if="isMerchant">一次连续向导完成信息填报、证照自动识别预填与提交；主体与经营资质独立记录效力，单证有误可单独补正。</p>
      <p v-else-if="isReviewer">统一待审队列排序、左原件高清大图缩放旋转、右填报与 AI 差异高亮对照、主体与经营资质同页一次性出结果。</p>
      <p v-else-if="isAdmin">负责商户主体归属争议、重复身份与类型异常治理；商户双认证审核结论由平台认证审核员独立作出。</p>
      <p v-else>当前身份不具备商户入驻或审核权限。</p>
    </div>
    <button v-if="isMerchant" type="button" class="button secondary" :disabled="working" @click="run(refreshMerchantOwnStatus)">刷新入驻进度</button>
  </div>

  <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>
  <div v-if="notice" class="success-banner" role="status">{{ notice }}</div>

  <!-- ===================== 商户视角（P-02 一站式入驻 + P-15 进度引导） ===================== -->
  <template v-if="isMerchant">
    <MerchantOnboardingGuide :status="status" current-page="/merchant-certifications" />

    <!-- 未建档：直接呈现 3 步一站式连续入驻向导（无 AI 手选/非官方模拟） -->
    <MerchantOnboardingWizard v-if="!status" :status="null" @submitted="handleOnboardingSubmitted" />

    <!-- 已建档：双轨独立状态卡 + 按需单项补正/更新向导 -->
    <template v-else>
      <MerchantOnboardingWizard
        v-if="activeStageEditor"
        :status="status"
        :stage-only="activeStageEditor"
        @submitted="handleOnboardingSubmitted"
        @cancel="activeStageEditor = ''"
      />

      <section class="card">
        <div class="card-header">
          <div>
            <h2>主体认证与经营资质双轨状态</h2>
            <p>
              商户：<strong>{{ status.registrationIdentitySummary || status.merchantRef }}</strong>
              · {{ MERCHANT_TYPE_LABELS[status.merchantTypeCode] || status.merchantTypeCode }}
              · 注册态：{{ REGISTRATION_STATUS_LABELS[status.registrationStatusCode] || status.registrationStatusCode }}
            </p>
          </div>
          <button
            v-if="status.subjectUsable && status.qualificationUsable"
            type="button"
            class="button secondary small"
            :disabled="working"
            @click="loadSummary"
          >
            查看双认证最小有效摘要
          </button>
        </div>

        <div class="grid two">
          <article v-for="stageKey in ['subject', 'qualification']" :key="stageKey" class="dual-track-card">
            <div class="dual-head">
              <h3>{{ stageKey === 'subject' ? '主体认证' : '经营资质认证' }}</h3>
              <span
                class="badge"
                :class="{
                  danger: status[stageKey]?.processStatusCode === 'CORRECTION_REQUIRED' || status[stageKey]?.currentEffectStatusCode === 'REJECTED',
                  warning: status[stageKey]?.processStatusCode === 'IN_REVIEW' || !status[stageKey],
                }"
              >
                {{ status[stageKey]
                  ? `${EFFECT_STATUS_LABELS[status[stageKey].currentEffectStatusCode] || status[stageKey].currentEffectStatusCode} · ${PROCESS_STATUS_LABELS[status[stageKey].processStatusCode] || status[stageKey].processStatusCode}`
                  : '尚未提交' }}
              </span>
            </div>

            <template v-if="status[stageKey]">
              <div v-if="status[stageKey].processStatusCode === 'CORRECTION_REQUIRED'" class="error-banner" style="margin: 10px 0">
                <strong>审核打回补正：</strong>{{ status[stageKey].decisionReason || '请重新核对并补充材料' }}
                <template v-if="status[stageKey].correctionScope"> · 范围：{{ status[stageKey].correctionScope }}</template>
                <template v-if="status[stageKey].rectificationDueAt"> · 截止：{{ formatDate(status[stageKey].rectificationDueAt) }}</template>
              </div>
              <dl class="definition-list">
                <dt>提交引用</dt>
                <dd class="code-value">{{ status[stageKey].submissionRef }}</dd>
                <dt>审核结论</dt>
                <dd>{{ DECISION_LABELS[status[stageKey].decisionCode] || '待审核' }}</dd>
                <dt>当前可用</dt>
                <dd>{{ (stageKey === 'subject' ? status.subjectUsable : status.qualificationUsable) ? '可用' : '暂不可用' }}</dd>
                <dt v-if="stageKey === 'qualification'">主体联动门禁</dt>
                <dd v-if="stageKey === 'qualification'">{{ status[stageKey].subjectApplicabilityGateCode || 'CLEAR' }}</dd>
                <dt>有效期</dt>
                <dd>{{ status[stageKey].effectiveAt ? `${formatDate(status[stageKey].effectiveAt)} 至 ${status[stageKey].expiresAt ? formatDate(status[stageKey].expiresAt) : '长期有效'}` : '待核定' }}</dd>
              </dl>

              <div v-if="status[stageKey].materials?.length" class="saved-materials">
                <h4>已保存的证照与填报信息</h4>
                <div v-for="mat in status[stageKey].materials" :key="mat.materialRef" class="saved-mat-item">
                  <strong>{{ MATERIAL_LABELS[mat.materialCode] || mat.materialCode }}</strong>
                  <dl v-if="mat.structuredFields && Object.keys(mat.structuredFields).length" class="definition-list" style="margin-top: 6px">
                    <template v-for="(val, key) in mat.structuredFields" :key="key">
                      <dt>{{ STRUCTURED_FIELD_LABELS[key] || key }}</dt>
                      <dd>{{ val }}</dd>
                    </template>
                  </dl>
                  <div v-if="mat.files?.length" class="toolbar" style="margin-top: 8px">
                    <button
                      v-for="file in mat.files"
                      :key="file.fileRef"
                      type="button"
                      class="button secondary small"
                      :disabled="working"
                      @click="downloadOwnFile(file)"
                    >
                      查看原件（{{ file.objectMime }} · {{ Math.max(1, Math.round((file.objectSizeBytes || 0) / 1024)) }} KB）
                    </button>
                  </div>
                </div>
              </div>
            </template>
            <p v-else class="muted">本项尚未提交，请点击下方按钮补充材料。</p>

            <div v-if="canSubmitStage(stageKey)" class="form-actions" style="margin-top: 14px">
              <button
                type="button"
                class="button"
                :class="status[stageKey]?.processStatusCode === 'CORRECTION_REQUIRED' ? 'teal' : 'secondary'"
                :disabled="working"
                @click="activeStageEditor = stageKey"
              >
                {{ stageActionLabel(stageKey) }}
              </button>
            </div>
          </article>
        </div>

        <div v-if="summary" class="grid two" style="margin-top: 18px">
          <section v-for="stageKey in ['subject', 'qualification']" :key="stageKey" class="dual-track-card">
            <h3>{{ stageKey === 'subject' ? '主体最小有效摘要' : '经营资质最小有效摘要' }}</h3>
            <dl class="definition-list">
              <dt>效力 / 版本</dt>
              <dd>{{ EFFECT_STATUS_LABELS[summary[stageKey].currentEffectStatusCode] || summary[stageKey].currentEffectStatusCode }} · v{{ summary[stageKey].certificationVersion }}</dd>
              <dt>适用材料</dt>
              <dd>{{ summary[stageKey].applicableMaterialCodes.map(c => MATERIAL_LABELS[c] || c).join('、') }}</dd>
            </dl>
            <pre class="structured-result">{{ JSON.stringify(summary[stageKey].minimumStructuredSummary, null, 2) }}</pre>
          </section>
        </div>
      </section>
    </template>
  </template>

  <!-- ===================== 审核员 & 平台管理员视角 ===================== -->
  <template v-else-if="isReviewer || isAdmin">
    <section class="card">
      <div class="card-header">
        <div>
          <h2>{{ isReviewer ? '统一待审队列' : '平台商户注册治理列表' }}</h2>
          <p>{{ isReviewer ? '支持按时间排序与商户类型筛选；点击“进入审单台”在一页内对照原件与 AI 候选并一次性出结果。' : '支持核查注册归属争议、重复主体与类型异常，或只读打开审单台核对材料与转派审核员。' }}</p>
        </div>
        <button class="button secondary" type="button" :disabled="listLoading || working" @click="loadMerchantList(merchantPage.pageNum || 1)">
          {{ listLoading ? '加载中…' : '刷新队列' }}
        </button>
      </div>

      <form class="toolbar queue-filters" @submit.prevent="loadMerchantList(1)">
        <div class="field">
          <label for="q-proc-filter">审核流程状态</label>
          <select id="q-proc-filter" v-model="listFilters.processStatusCode">
            <option value="">全部流程状态</option>
            <option value="IN_REVIEW">待审核（IN_REVIEW）</option>
            <option value="CORRECTION_REQUIRED">待商户补正（CORRECTION_REQUIRED）</option>
            <option value="CLOSED">已办结（CLOSED）</option>
          </select>
        </div>
        <div class="field">
          <label for="q-type-filter">商户类型</label>
          <select id="q-type-filter" v-model="listFilters.merchantTypeCode">
            <option value="">全部类型</option>
            <option value="FIXED_FOOD_MERCHANT">固定经营食品商户</option>
            <option value="FOOD_STALL">浙江食品摊贩</option>
          </select>
        </div>
        <div class="field">
          <label for="q-reg-filter">注册状态</label>
          <select id="q-reg-filter" v-model="listFilters.registrationStatusCode">
            <option value="">全部注册状态</option>
            <option value="IN_PROGRESS">入驻核验中</option>
            <option value="IDENTITY_OWNERSHIP_DISPUTED">主体归属争议</option>
            <option value="MERCHANT_TYPE_REVIEW_REQUIRED">商户类型核对中</option>
            <option value="REGISTRATION_COMPLETED">已确认建档</option>
            <option value="CORRECTION_REQUIRED">资料待补正</option>
            <option value="NOT_ESTABLISHED">注册未成立</option>
          </select>
        </div>
        <div class="field">
          <label for="q-sort">队列排序</label>
          <select id="q-sort" v-model="listFilters.sortBy">
            <option value="CREATED_ASC">最早提交优先（FIFO）</option>
            <option value="CREATED_DESC">最新提交优先</option>
            <option value="UPDATED_DESC">最近更新优先</option>
          </select>
        </div>
        <button class="button secondary" type="submit" :disabled="listLoading">应用筛选</button>
      </form>

      <div v-if="!listLoading && !merchantList.length" class="empty-state">暂无符合当前筛选条件的商户记录。</div>
      <div v-else class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>商户名称 / 引用</th>
              <th>商户类型</th>
              <th>注册状态</th>
              <th>主体认证</th>
              <th>经营资质</th>
              <th>责任审核员</th>
              <th>提交时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in merchantList" :key="item.merchantRef" :class="{ 'selected-row': item.merchantRef === merchantRef }">
              <td>
                <strong>{{ item.registrationIdentitySummary || '未填写名称' }}</strong>
                <small class="code-value">{{ item.merchantRef }}</small>
              </td>
              <td>{{ MERCHANT_TYPE_LABELS[item.merchantTypeCode] || item.merchantTypeCode }}</td>
              <td>
                <span class="badge" :class="{ danger: ['IDENTITY_OWNERSHIP_DISPUTED', 'MERCHANT_TYPE_REVIEW_REQUIRED', 'NOT_ESTABLISHED'].includes(item.registrationStatusCode), warning: item.registrationStatusCode === 'IN_PROGRESS' }">
                  {{ REGISTRATION_STATUS_LABELS[item.registrationStatusCode] || item.registrationStatusCode }}
                </span>
                <small>v{{ item.registrationVersion }}</small>
              </td>
              <td>
                <strong>{{ EFFECT_STATUS_LABELS[item.subjectEffectStatusCode] || '未提交' }}</strong>
                <small>{{ PROCESS_STATUS_LABELS[item.subjectProcessStatusCode] || '—' }}</small>
              </td>
              <td>
                <strong>{{ EFFECT_STATUS_LABELS[item.qualificationEffectStatusCode] || '未提交' }}</strong>
                <small>{{ PROCESS_STATUS_LABELS[item.qualificationProcessStatusCode] || '—' }}</small>
              </td>
              <td>{{ item.assignedReviewerLogin || '待认领' }}</td>
              <td><small>{{ formatDate(item.createdAt) }}</small></td>
              <td>
                <button
                  class="button small"
                  :class="item.merchantRef === merchantRef ? 'teal' : 'secondary'"
                  type="button"
                  :disabled="working"
                  @click="openWorkbench(item.merchantRef)"
                >
                  {{ isReviewer ? '进入审单台' : '核查详情' }}
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <PageControls :page="merchantPage" :loading="listLoading" @change="loadMerchantList" />
    </section>

    <!-- 平台管理员专属：商户注册争议解决 / 手动确认建档卡片 -->
    <section v-if="isAdmin && workbench" class="card">
      <div class="card-header">
        <div>
          <h2>平台管理员注册治理确认</h2>
          <p>仅用于解决归属争议、重复主体或人工确认商户注册建档；商户主体与经营资质认证仍由审核员独立审核。</p>
        </div>
      </div>
      <form class="form-grid" @submit.prevent="completeRegistration">
        <div class="field">
          <label for="admin-mer-ref">商户引用</label>
          <input id="admin-mer-ref" v-model.trim="merchantRef" readonly />
        </div>
        <div class="field">
          <label for="admin-reg-ver">当前注册版本</label>
          <input id="admin-reg-ver" v-model.number="completion.expectedVersion" type="number" min="0" required />
        </div>
        <div class="field wide">
          <label for="admin-reg-reason">平台管理员核实与确认依据 *</label>
          <textarea id="admin-reg-reason" v-model.trim="completion.reasonSummary" required maxlength="1000" placeholder="例如：经核实主体归属清晰无重复冒用，确认注册建档完成"></textarea>
        </div>
        <div class="form-actions wide">
          <button
            class="button teal"
            type="submit"
            :disabled="working || workbench.registrationStatusCode === 'REGISTRATION_COMPLETED'"
          >
            {{ workbench.registrationStatusCode === 'REGISTRATION_COMPLETED' ? '当前已是注册完成态' : '确认商户注册完成' }}
          </button>
        </div>
      </form>
    </section>

    <!-- 审单工作台（审核员完整审单，管理员只读核查+转派） -->
    <ReviewerWorkbenchPanel
      v-if="workbench"
      :workbench="workbench"
      :is-reviewer="isReviewer"
      :is-admin="isAdmin"
      @updated="handleWorkbenchUpdated"
    />
  </template>

  <p v-else class="info-banner">当前身份没有商户认证办理权限。</p>
</template>

<style scoped>
.queue-filters { margin-bottom: 14px; align-items: flex-end; }
.selected-row { background: var(--teal-soft); }
.dual-track-card {
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: #fafcfd;
}
.dual-head {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.saved-materials {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed var(--line-strong);
}
.saved-materials h4 { margin: 0 0 8px; font-size: 13px; color: var(--navy); }
.saved-mat-item {
  padding: 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: white;
  margin-bottom: 8px;
  font-size: 12.5px;
}
</style>
