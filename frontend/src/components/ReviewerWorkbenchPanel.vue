<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import {
  assignMerchantWorkbench,
  correctAiAssistance,
  readMerchantCertificationFile,
  reportWorkbenchDispute,
  submitWorkbenchDecisions,
} from '../api/merchant.js'
import {
  canReviewCertification,
  DECISION_LABELS,
  EFFECT_STATUS_LABELS,
  MATCH_STATUS_LABELS,
  MATERIAL_LABELS,
  MERCHANT_TYPE_LABELS,
  PROCESS_STATUS_LABELS,
  REGISTRATION_STATUS_LABELS,
  STRUCTURED_FIELD_LABELS,
} from '../shared/certification.js'
import { aiDisposition } from '../shared/ai.js'
import { errorText, formatDate, toIso } from '../shared/view.js'

const props = defineProps({
  workbench: { type: Object, required: true },
  isReviewer: { type: Boolean, default: false },
  isAdmin: { type: Boolean, default: false },
})
const emit = defineEmits(['updated'])

const busy = ref(false)
const error = ref(null)
const notice = ref('')

// 原件看图器状态
const activeFileKey = ref('')
const previewUrl = ref('')
const previewMime = ref('')
const previewLoading = ref(false)
const previewError = ref('')
const zoom = ref(1)
const rotation = ref(0)
const blobCache = new Map()

// 认领 / 转派 & 上报争议状态
const targetReviewerRef = ref('')
const assignReason = ref('')
const showDisputeForm = ref(false)
const disputeForm = reactive({ disputeKind: 'OWNERSHIP_DISPUTE', reasonSummary: '' })

// 结构化 AI 纠错状态（零手写 JSON）
const editingAiTaskRef = ref('')
const aiFixForm = reactive({
  name: '',
  document_number: '',
  holder: '',
  address: '',
  business_scope: '',
  valid_from: '',
  valid_until: '',
  long_term: false,
  issuing_authority: '',
  correctionReason: '',
})

function defaultFutureDue(days = 3) {
  const dt = new Date(Date.now() + days * 24 * 3600 * 1000)
  const pad = n => String(n).padStart(2, '0')
  return `${dt.getFullYear()}-${pad(dt.getMonth() + 1)}-${pad(dt.getDate())}T${pad(dt.getHours())}:${pad(dt.getMinutes())}`
}

// 主体 & 资质同页并行核验表单
const subjectForm = reactive({
  enabled: false,
  conclusionCode: 'APPROVED',
  reasonSummary: '',
  correctionScope: '',
  rectificationDueAt: defaultFutureDue(3),
  existingBasisStillValid: true,
  invalidationReasonCode: 'SUBSTANTIVE_CHANGE',
})

const qualForm = reactive({
  enabled: false,
  conclusionCode: 'APPROVED',
  reasonSummary: '',
  correctionScope: '',
  rectificationDueAt: defaultFutureDue(3),
  existingBasisStillValid: true,
  invalidationReasonCode: 'SUBSTANTIVE_CHANGE',
  exemptFixedLicenses: false,
})

const allFiles = computed(() => {
  const items = []
  const pushStage = (stageKey, stageLabel, current) => {
    for (const mat of current?.materials || []) {
      for (const f of mat.files || []) {
        items.push({
          key: `${stageKey}:${mat.materialRef}:${f.fileRef}`,
          stageKey,
          stageLabel,
          materialCode: mat.materialCode,
          materialLabel: MATERIAL_LABELS[mat.materialCode] || mat.materialCode,
          fileRef: f.fileRef,
          objectMime: f.objectMime,
          objectSizeBytes: f.objectSizeBytes,
        })
      }
    }
  }
  pushStage('subject', '主体认证', props.workbench.subject)
  pushStage('qualification', '经营资质', props.workbench.qualification)
  return items
})

const activeFile = computed(() => allFiles.value.find(item => item.key === activeFileKey.value) || null)

const subjectReviewable = computed(() => canReviewCertification(props.workbench.subject))
const qualReviewable = computed(() => canReviewCertification(props.workbench.qualification))

const subjectWillBeValid = computed(() => {
  if (subjectForm.enabled) {
    return subjectForm.conclusionCode === 'APPROVED'
  }
  return Boolean(props.workbench.subjectUsable)
})

const registrationBlocked = computed(() =>
  ['IDENTITY_OWNERSHIP_DISPUTED', 'MERCHANT_TYPE_REVIEW_REQUIRED', 'NOT_ESTABLISHED']
    .includes(props.workbench.registrationStatusCode))

const needsExemptOption = computed(() => {
  if (props.workbench.merchantTypeCode !== 'FIXED_FOOD_MERCHANT') return false
  const mats = props.workbench.qualification?.materials || []
  return mats.length > 0 && !mats.some(m => ['MAT-FQ-001', 'MAT-FQ-002', 'MAT-FQ-003'].includes(m.materialCode) && m.applicabilityCode !== 'NOT_APPLICABLE')
})

function clearBlobCache() {
  for (const url of blobCache.values()) {
    URL.revokeObjectURL(url)
  }
  blobCache.clear()
  previewUrl.value = ''
  previewMime.value = ''
}

onBeforeUnmount(clearBlobCache)

async function selectFile(item) {
  if (!item) {
    activeFileKey.value = ''
    previewUrl.value = ''
    previewMime.value = ''
    return
  }
  activeFileKey.value = item.key
  zoom.value = 1
  rotation.value = 0
  previewError.value = ''
  const cacheKey = `${props.workbench.merchantRef}:${item.fileRef}`
  if (blobCache.has(cacheKey)) {
    previewUrl.value = blobCache.get(cacheKey)
    previewMime.value = item.objectMime
    return
  }
  previewLoading.value = true
  try {
    const blob = await readMerchantCertificationFile(props.workbench.merchantRef, item.fileRef)
    const url = URL.createObjectURL(blob)
    blobCache.set(cacheKey, url)
    if (activeFileKey.value === item.key) {
      previewUrl.value = url
      previewMime.value = item.objectMime || blob.type
    }
  } catch (caught) {
    previewError.value = errorText(caught)
  } finally {
    previewLoading.value = false
  }
}

function downloadActiveFile() {
  if (!activeFile.value || !previewUrl.value) return
  const ext = previewMime.value === 'application/pdf' ? '.pdf' : previewMime.value === 'image/png' ? '.png' : '.jpg'
  const link = document.createElement('a')
  link.href = previewUrl.value
  link.download = `${activeFile.value.fileRef}${ext}`
  link.click()
}

function resetFormsFromWorkbench() {
  error.value = null
  subjectForm.enabled = subjectReviewable.value
  subjectForm.conclusionCode = 'APPROVED'
  subjectForm.reasonSummary = ''
  subjectForm.correctionScope = ''
  subjectForm.rectificationDueAt = defaultFutureDue(3)
  subjectForm.existingBasisStillValid = true

  qualForm.enabled = qualReviewable.value
  qualForm.conclusionCode = 'APPROVED'
  qualForm.reasonSummary = ''
  qualForm.correctionScope = ''
  qualForm.rectificationDueAt = defaultFutureDue(3)
  qualForm.existingBasisStillValid = true
  qualForm.exemptFixedLicenses = needsExemptOption.value

  targetReviewerRef.value = props.workbench.assignedReviewerRef || ''
  editingAiTaskRef.value = ''
  showDisputeForm.value = false
}

watch(() => props.workbench.merchantRef, () => {
  clearBlobCache()
  notice.value = ''
  resetFormsFromWorkbench()
  if (allFiles.value.length) {
    selectFile(allFiles.value[0])
  } else {
    selectFile(null)
  }
}, { immediate: true })

watch(() => [props.workbench.subject?.version, props.workbench.qualification?.version, props.workbench.registrationVersion], () => {
  resetFormsFromWorkbench()
  if (!activeFile.value && allFiles.value.length) {
    selectFile(allFiles.value[0])
  }
})

watch(subjectWillBeValid, (valid) => {
  if (!valid && qualForm.conclusionCode === 'APPROVED') {
    qualForm.conclusionCode = 'CORRECTION_REQUIRED'
  }
})

function applyReasonChip(target, reason) {
  if (target.conclusionCode === 'APPROVED') {
    target.conclusionCode = 'CORRECTION_REQUIRED'
  }
  if (!target.reasonSummary) {
    target.reasonSummary = reason
  } else if (!target.reasonSummary.includes(reason)) {
    target.reasonSummary = `${target.reasonSummary}；${reason}`
  }
  if (target.conclusionCode === 'CORRECTION_REQUIRED' && !target.correctionScope) {
    target.correctionScope = reason
  }
}

function setDueDays(target, days) {
  target.rectificationDueAt = defaultFutureDue(days)
}

function canCorrectAiTask(task) {
  return props.isReviewer
    && props.workbench.reviewerDutyActive
    && task?.version != null
    && ['FAILED', 'LOW_CONFIDENCE', 'UNRECOGNIZED', 'CONFLICT', 'PENDING_MANUAL', 'TRANSFERRED_TO_HUMAN']
      .includes(task.taskStatusCode)
}

function openAiCorrection(task) {
  editingAiTaskRef.value = task.taskRef
  let fields = {}
  try {
    const parsed = JSON.parse(task.candidateResultJson || '{}')
    if (Array.isArray(parsed)) {
      fields = parsed.find(x => x?.result?.fields)?.result?.fields || {}
    } else if (parsed?.fields) {
      fields = parsed.fields
    } else if (parsed && typeof parsed === 'object') {
      fields = parsed
    }
  } catch {
    fields = {}
  }
  aiFixForm.name = fields.name || ''
  aiFixForm.document_number = fields.document_number || ''
  aiFixForm.holder = fields.holder || ''
  aiFixForm.address = fields.address || ''
  aiFixForm.business_scope = fields.business_scope || ''
  aiFixForm.valid_from = fields.valid_from || ''
  aiFixForm.valid_until = fields.valid_until || ''
  aiFixForm.long_term = Boolean(fields.long_term)
  aiFixForm.issuing_authority = fields.issuing_authority || ''
  aiFixForm.correctionReason = ''
}

async function saveAiCorrection(task) {
  if (!aiFixForm.correctionReason.trim()) {
    error.value = new Error('请填写人工纠正理由。')
    return
  }
  busy.value = true
  error.value = null
  notice.value = ''
  try {
    const structuredPayload = {
      name: aiFixForm.name.trim() || null,
      document_number: aiFixForm.document_number.trim() || null,
      holder: aiFixForm.holder.trim() || null,
      address: aiFixForm.address.trim() || null,
      business_scope: aiFixForm.business_scope.trim() || null,
      valid_from: aiFixForm.valid_from.trim() || null,
      valid_until: aiFixForm.valid_until.trim() || null,
      long_term: Boolean(aiFixForm.long_term),
      issuing_authority: aiFixForm.issuing_authority.trim() || null,
    }
    await correctAiAssistance(task.taskRef, {
      expectedVersion: task.version,
      correctedResultJson: JSON.stringify(structuredPayload),
      correctionReason: aiFixForm.correctionReason.trim(),
    })
    editingAiTaskRef.value = ''
    notice.value = '已保存结构化人工纠错，原 AI 候选记录已留档；上方字段对照表已刷新。'
    emit('updated')
  } catch (caught) {
    error.value = caught
  } finally {
    busy.value = false
  }
}

async function claimForSelf() {
  busy.value = true
  error.value = null
  notice.value = ''
  try {
    const res = await assignMerchantWorkbench(props.workbench.merchantRef, { reasonSummary: '审单台认领审核任务' })
    notice.value = `已认领本单（当前责任审核员：${res.assignedReviewerLogin}）。`
    emit('updated')
  } catch (caught) {
    error.value = caught
  } finally {
    busy.value = false
  }
}

async function reassignTask() {
  if (!targetReviewerRef.value) {
    error.value = new Error('请先选择目标审核员。')
    return
  }
  busy.value = true
  error.value = null
  notice.value = ''
  try {
    const res = await assignMerchantWorkbench(props.workbench.merchantRef, {
      targetReviewerAccountRef: targetReviewerRef.value,
      reasonSummary: assignReason.value.trim() || '审单台转派审核任务',
    })
    assignReason.value = ''
    notice.value = `任务已转派给 ${res.assignedReviewerLogin}（交接 ${res.transferredCount} 条待办）。`
    emit('updated')
  } catch (caught) {
    error.value = caught
  } finally {
    busy.value = false
  }
}

async function escalateDispute() {
  if (!disputeForm.reasonSummary.trim()) {
    error.value = new Error('请填写争议情况说明。')
    return
  }
  busy.value = true
  error.value = null
  notice.value = ''
  try {
    await reportWorkbenchDispute(props.workbench.merchantRef, {
      expectedVersion: props.workbench.registrationVersion,
      disputeKind: disputeForm.disputeKind,
      reasonSummary: disputeForm.reasonSummary.trim(),
    })
    disputeForm.reasonSummary = ''
    showDisputeForm.value = false
    notice.value = '已上报归属/类型争议并生成平台管理员待办，批准通道已同步阻断等待平台管理员处置。'
    emit('updated')
  } catch (caught) {
    error.value = caught
  } finally {
    busy.value = false
  }
}

function buildStagePayload(formState, current, isQualification) {
  if (!formState.reasonSummary.trim()) {
    throw new Error(`请填写${isQualification ? '经营资质' : '主体认证'}的人工核实依据与结论说明。`)
  }
  if (formState.conclusionCode === 'CORRECTION_REQUIRED') {
    if (!formState.correctionScope.trim()) {
      throw new Error(`要求补正时请填写${isQualification ? '经营资质' : '主体认证'}的补正要求范围。`)
    }
    if (!formState.rectificationDueAt) {
      throw new Error('请设置未来的补正截止时间。')
    }
  }
  return {
    expectedVersion: current.version,
    conclusionCode: formState.conclusionCode,
    reasonSummary: formState.reasonSummary.trim(),
    ...(formState.correctionScope.trim() ? { correctionScope: formState.correctionScope.trim() } : {}),
    ...(formState.conclusionCode === 'CORRECTION_REQUIRED' ? { rectificationDueAt: toIso(formState.rectificationDueAt) } : {}),
    ...(formState.conclusionCode === 'REJECTED' ? {
      existingBasisStillValid: formState.existingBasisStillValid,
      ...(!formState.existingBasisStillValid ? { invalidationReasonCode: formState.invalidationReasonCode } : {}),
    } : {}),
    ...(isQualification && formState.conclusionCode === 'APPROVED' && formState.exemptFixedLicenses
      ? { exemptFixedLicenses: true } : {}),
  }
}

async function submitDecisions() {
  busy.value = true
  error.value = null
  notice.value = ''
  try {
    const payload = {}
    if (subjectForm.enabled && subjectReviewable.value) {
      payload.subjectDecision = buildStagePayload(subjectForm, props.workbench.subject, false)
    }
    if (qualForm.enabled && qualReviewable.value) {
      if (qualForm.conclusionCode === 'APPROVED' && !subjectWillBeValid.value) {
        throw new Error('主体认证尚未有效，经营资质不得直接通过；可先仅审主体或将资质打回补正。')
      }
      payload.qualificationDecision = buildStagePayload(qualForm, props.workbench.qualification, true)
    }
    if (!payload.subjectDecision && !payload.qualificationDecision) {
      throw new Error('请至少勾选一项当前可审核的认证并提交结论。')
    }
    const updated = await submitWorkbenchDecisions(props.workbench.merchantRef, payload)
    notice.value = `审核结论已一次提交：主体（${EFFECT_STATUS_LABELS[updated.subject?.currentEffectStatusCode] || '—'} / ${PROCESS_STATUS_LABELS[updated.subject?.processStatusCode] || '—'}），经营资质（${EFFECT_STATUS_LABELS[updated.qualification?.currentEffectStatusCode] || '—'} / ${PROCESS_STATUS_LABELS[updated.qualification?.processStatusCode] || '—'}）。`
    emit('updated')
  } catch (caught) {
    error.value = caught
  } finally {
    busy.value = false
  }
}

const mismatchCount = computed(() =>
  (props.workbench.fieldComparisons || []).filter(c => c.matchStatus === 'MISMATCH').length)
</script>

<template>
  <section class="card workbench-root">
    <!-- 顶部状态与任务归属栏 -->
    <div class="workbench-top">
      <div>
        <span class="eyebrow">REVIEW WORKBENCH</span>
        <h2>{{ workbench.registrationIdentitySummary || '未填写商户名称' }}</h2>
        <p class="muted">
          {{ MERCHANT_TYPE_LABELS[workbench.merchantTypeCode] || workbench.merchantTypeCode }}
          · <span class="code-value">{{ workbench.merchantRef }}</span>
          · 注册态：<strong>{{ REGISTRATION_STATUS_LABELS[workbench.registrationStatusCode] || workbench.registrationStatusCode }}</strong>（v{{ workbench.registrationVersion }}）
        </p>
      </div>
      <div class="workbench-assign-box">
        <div class="assign-meta">
          <span class="badge" :class="{ warning: !workbench.assignedReviewerLogin }">
            当前责任人：{{ workbench.assignedReviewerLogin || '待认领' }}
          </span>
          <button
            v-if="isReviewer && !workbench.reviewerDutyActive && (subjectReviewable || qualReviewable)"
            type="button"
            class="button teal small"
            :disabled="busy"
            @click="claimForSelf"
          >
            一键认领此单
          </button>
          <button
            v-if="isReviewer && !registrationBlocked"
            type="button"
            class="button danger small"
            :disabled="busy"
            @click="showDisputeForm = !showDisputeForm"
          >
            {{ showDisputeForm ? '取消上报' : '上报归属 / 类型争议' }}
          </button>
        </div>
        <div v-if="(isReviewer || isAdmin) && workbench.availableReviewers?.length" class="assign-transfer">
          <select v-model="targetReviewerRef" aria-label="选择转派目标审核员">
            <option value="">选择转派审核员…</option>
            <option v-for="rev in workbench.availableReviewers" :key="rev.accountRef" :value="rev.accountRef">
              {{ rev.loginIdentifier }}
            </option>
          </select>
          <input v-model.trim="assignReason" maxlength="500" placeholder="转派说明（选填）" />
          <button type="button" class="button secondary small" :disabled="busy || !targetReviewerRef" @click="reassignTask">转派</button>
        </div>
      </div>
    </div>

    <div v-if="workbench.duplicateIdentitySuspected || registrationBlocked" class="error-banner" role="alert">
      <strong v-if="workbench.duplicateIdentitySuspected">重复主体风险预警：</strong>
      <span v-if="workbench.duplicateIdentitySuspected">系统检测到该商户主体识别指纹与平台已有活跃商户重复！请务必核对原件真实归属，必要时上报平台管理员处置。</span>
      <span v-if="registrationBlocked"> 当前商户处于【{{ REGISTRATION_STATUS_LABELS[workbench.registrationStatusCode] }}】，须由平台管理员完成注册治理后方可批准认证。</span>
    </div>

    <form v-if="showDisputeForm && isReviewer" class="dispute-panel" @submit.prevent="escalateDispute">
      <h3>上报主体归属 / 商户类型争议交平台管理员</h3>
      <p class="muted">发现疑似冒用营业执照、重复主体或商户类型错选时，可转交平台管理员按治理权限处置，审核员不越权裁决争议。</p>
      <div class="form-grid">
        <div class="field">
          <label for="wb-dispute-kind">争议类别</label>
          <select id="wb-dispute-kind" v-model="disputeForm.disputeKind">
            <option value="OWNERSHIP_DISPUTE">主体归属存疑 / 疑似冒用</option>
            <option value="DUPLICATE_IDENTITY">重复主体证照</option>
            <option value="MERCHANT_TYPE_MISMATCH">固定商户 / 摊贩类型错选</option>
          </select>
        </div>
        <div class="field wide">
          <label for="wb-dispute-reason">争议核查依据与说明 *</label>
          <textarea id="wb-dispute-reason" v-model.trim="disputeForm.reasonSummary" required maxlength="1000"></textarea>
        </div>
      </div>
      <div class="form-actions" style="margin-top: 10px">
        <button class="button danger" type="submit" :disabled="busy">确认上报交平台管理员</button>
      </div>
    </form>

    <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>
    <div v-if="notice" class="success-banner" role="status">{{ notice }}</div>

    <!-- 左右分栏：左原件高清大图 + 右填报/AI差异高亮对照 -->
    <div class="workbench-split">
      <!-- 左栏：原件高清大图 -->
      <div class="viewer-column">
        <div class="panel-title-bar">
          <h3>证照原件高清核验（{{ allFiles.length }} 份）</h3>
          <div v-if="activeFile" class="toolbar">
            <button type="button" class="button secondary small" @click="zoom = Math.max(0.5, Number((zoom - 0.25).toFixed(2)))">缩小 -</button>
            <span class="zoom-label">{{ Math.round(zoom * 100) }}%</span>
            <button type="button" class="button secondary small" @click="zoom = Math.min(3, Number((zoom + 0.25).toFixed(2)))">放大 +</button>
            <button type="button" class="button secondary small" @click="rotation = (rotation - 90) % 360">左转 90°</button>
            <button type="button" class="button secondary small" @click="rotation = (rotation + 90) % 360">右转 90°</button>
            <button type="button" class="button secondary small" @click="zoom = 1; rotation = 0">还原</button>
            <button type="button" class="button secondary small" :disabled="!previewUrl" @click="downloadActiveFile">下载</button>
          </div>
        </div>

        <div v-if="allFiles.length" class="file-tabs">
          <button
            v-for="file in allFiles"
            :key="file.key"
            type="button"
            class="file-tab"
            :class="{ active: activeFileKey === file.key }"
            @click="selectFile(file)"
          >
            <span>{{ file.stageLabel }}</span>
            <strong>{{ file.materialLabel }}</strong>
          </button>
        </div>

        <div class="viewer-stage">
          <p v-if="!allFiles.length" class="empty-state">该商户当前提交暂无上传图片或 PDF 附件。</p>
          <p v-else-if="previewLoading" class="empty-state">正在经服务端授权审计加载原件…</p>
          <p v-else-if="previewError" class="error-banner">{{ previewError }}</p>
          <template v-else-if="previewUrl">
            <iframe v-if="previewMime === 'application/pdf'" :src="previewUrl" class="pdf-frame" title="证照 PDF 预览" />
            <div v-else class="img-viewport">
              <img
                :src="previewUrl"
                :alt="activeFile?.materialLabel || '证照原件'"
                class="cert-image"
                :style="{ transform: `scale(${zoom}) rotate(${rotation}deg)` }"
              />
            </div>
          </template>
        </div>
        <small v-if="activeFile" class="muted">
          原件引用：{{ activeFile.fileRef }} · {{ activeFile.objectMime }} · {{ Math.max(1, Math.round((activeFile.objectSizeBytes || 0) / 1024)) }} KB（每次读取已留存访问审计，不缓存）
        </small>
      </div>

      <!-- 右栏：商户填报 vs AI 识别差异高亮对照 + 结构化 AI 纠错 -->
      <div class="compare-column">
        <div class="panel-title-bar">
          <h3>商户填报 vs AI 识别对照</h3>
          <span v-if="mismatchCount > 0" class="badge danger">发现 {{ mismatchCount }} 处差异</span>
          <span v-else-if="workbench.fieldComparisons?.length" class="badge">暂未发现字段冲突</span>
        </div>
        <p class="info-banner" style="margin: 0 0 12px">
          AI 提取结果未经官方验真，仅用于辅助比对；请以左侧原件为准作出人工认证结论。
        </p>

        <div v-if="workbench.fieldComparisons?.length" class="table-wrap">
          <table class="compare-table">
            <thead>
              <tr>
                <th>字段</th>
                <th>商户填报</th>
                <th>AI 识别候选</th>
                <th>比对</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(row, idx) in workbench.fieldComparisons"
                :key="`${row.stage}-${row.fieldKey}-${idx}`"
                :class="{ 'row-mismatch': row.matchStatus === 'MISMATCH', 'row-match': row.matchStatus === 'MATCH' }"
              >
                <td>
                  <small class="stage-tag">{{ row.stage === 'SUBJECT' ? '主体' : '资质' }}</small>
                  <strong>{{ row.fieldLabel }}</strong>
                </td>
                <td>{{ row.merchantValue || '—' }}</td>
                <td>{{ row.aiValue || '—' }}</td>
                <td>
                  <span class="badge" :class="{ danger: row.matchStatus === 'MISMATCH', warning: ['AI_MISSING', 'MERCHANT_MISSING', 'UNAVAILABLE'].includes(row.matchStatus) }">
                    {{ MATCH_STATUS_LABELS[row.matchStatus] || row.matchStatus }}
                  </span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="empty-state">暂无可比对字段，请直接核对左侧原件与下方材料明细。</p>

        <!-- 关联 AI 辅助任务与结构化纠错 -->
        <div v-if="workbench.aiTasks?.length" class="ai-tasks-block">
          <h4>关联 AI 辅助记录（{{ workbench.aiTasks.length }}）</h4>
          <article v-for="task in workbench.aiTasks" :key="task.taskRef" class="ai-task-card">
            <div class="ai-task-head">
              <div>
                <strong>{{ task.submissionRef?.startsWith('scert_') ? '主体证照' : '经营资质' }}辅助任务</strong>
                <small class="code-value"> · {{ task.taskRef }} · v{{ task.version }}</small>
              </div>
              <span class="badge" :class="{ warning: task.taskStatusCode !== 'CORRECTED', danger: ['FAILED', 'CONFLICT', 'LOW_CONFIDENCE'].includes(task.taskStatusCode) }">
                {{ task.taskStatusCode }} · 置信度 {{ task.confidence ?? '—' }}
              </span>
            </div>
            <p class="muted" style="font-size: 12px; margin: 4px 0 8px">
              {{ aiDisposition(task) }}<template v-if="task.failureReason"> · {{ task.failureReason }}</template>
            </p>
            <div v-if="canCorrectAiTask(task)">
              <button
                type="button"
                class="button secondary small"
                :disabled="busy"
                @click="editingAiTaskRef === task.taskRef ? (editingAiTaskRef = '') : openAiCorrection(task)"
              >
                {{ editingAiTaskRef === task.taskRef ? '收起结构化纠错' : '结构化纠正 AI 识别错误' }}
              </button>
            </div>
            <form v-if="editingAiTaskRef === task.taskRef" class="ai-fix-form" @submit.prevent="saveAiCorrection(task)">
              <p class="muted" style="font-size: 12px; margin-bottom: 8px">直接修改识别有误的字段即可，系统自动保存结构化纠错并保留原 AI 记录（无需手写 JSON）。</p>
              <div class="form-grid">
                <div class="field"><label>主体/商户名称</label><input v-model.trim="aiFixForm.name" /></div>
                <div class="field"><label>统一社会信用代码/证照号</label><input v-model.trim="aiFixForm.document_number" /></div>
                <div class="field"><label>法定代表人/经营者</label><input v-model.trim="aiFixForm.holder" /></div>
                <div class="field"><label>发证机关</label><input v-model.trim="aiFixForm.issuing_authority" /></div>
                <div class="field wide"><label>住所/经营场所</label><input v-model.trim="aiFixForm.address" /></div>
                <div class="field wide"><label>经营范围</label><textarea v-model.trim="aiFixForm.business_scope"></textarea></div>
                <div class="field"><label>有效期起（YYYY-MM-DD）</label><input v-model.trim="aiFixForm.valid_from" placeholder="如 2024-01-01" /></div>
                <div class="field"><label>有效期止（YYYY-MM-DD）</label><input v-model.trim="aiFixForm.valid_until" :disabled="aiFixForm.long_term" placeholder="如 2034-01-01" /></div>
                <div class="field wide">
                  <label class="inline-check"><input v-model="aiFixForm.long_term" type="checkbox" /> 证面标注长期有效</label>
                </div>
                <div class="field wide"><label>人工纠正依据与说明 *</label><input v-model.trim="aiFixForm.correctionReason" required maxlength="1000" placeholder="例如：原件信用代码末位为 X，OCR 误识为 8" /></div>
              </div>
              <div class="form-actions" style="margin-top: 10px">
                <button type="submit" class="button teal small" :disabled="busy">保存结构化纠错</button>
                <button type="button" class="button secondary small" @click="editingAiTaskRef = ''">取消</button>
              </div>
            </form>
          </article>
        </div>

        <!-- 商户已提交全部材料结构化明细折叠 -->
        <details class="raw-details">
          <summary>查看商户提交的全部材料与结构化字段明细</summary>
          <div v-for="stage in [['主体认证', workbench.subject], ['经营资质', workbench.qualification]]" :key="stage[0]" style="margin-top: 10px">
            <strong>{{ stage[0] }}</strong>
            <div v-for="mat in stage[1]?.materials || []" :key="mat.materialRef" class="mat-detail-box">
              <p><strong>{{ MATERIAL_LABELS[mat.materialCode] || mat.materialCode }}</strong>（{{ mat.materialCode }} · v{{ mat.materialVersion }} · {{ mat.applicabilityCode }}）</p>
              <dl v-if="mat.structuredFields && Object.keys(mat.structuredFields).length" class="definition-list">
                <template v-for="(val, key) in mat.structuredFields" :key="key">
                  <dt>{{ STRUCTURED_FIELD_LABELS[key] || key }}</dt>
                  <dd>{{ val }}</dd>
                </template>
              </dl>
            </div>
          </div>
        </details>
      </div>
    </div>

    <!-- 底部：主体与经营资质同页并行核验与一次性出结果 -->
    <div v-if="isReviewer" class="decision-bar">
      <div class="card-header" style="margin-bottom: 12px">
        <div>
          <h3>一页并行核验并一次性出结果</h3>
          <p>可同时通过两项，或仅对单项证照打回补正；主体认证未有效时，经营资质不得直接通过。</p>
        </div>
        <span v-if="!workbench.reviewerDutyActive && (subjectReviewable || qualReviewable)" class="badge warning">
          请先在顶部点击「一键认领此单」后再提交结论
        </span>
      </div>

      <!-- 一键勾选常见驳回/补正原因 -->
      <div v-if="workbench.commonRejectionReasons?.length && (subjectReviewable || qualReviewable)" class="reason-chips-box">
        <span class="muted" style="font-size: 12px; font-weight: 700">快捷勾选常见驳回 / 补正原因：</span>
        <div class="reason-chips-row">
          <div v-for="reason in workbench.commonRejectionReasons" :key="reason" class="chip-pair">
            <span class="chip-text">{{ reason }}</span>
            <button v-if="subjectReviewable" type="button" class="chip-btn" @click="subjectForm.enabled = true; applyReasonChip(subjectForm, reason)">填入主体</button>
            <button v-if="qualReviewable" type="button" class="chip-btn" @click="qualForm.enabled = true; applyReasonChip(qualForm, reason)">填入资质</button>
          </div>
        </div>
      </div>

      <div class="grid two">
        <!-- 主体认证结论卡 -->
        <div class="stage-decision-card">
          <div class="stage-card-head">
            <label class="inline-check">
              <input v-model="subjectForm.enabled" type="checkbox" :disabled="!subjectReviewable" />
              <strong>主体认证结论</strong>
            </label>
            <span class="badge" :class="{ warning: workbench.subject?.processStatusCode !== 'CLOSED' }">
              {{ workbench.subject ? `${EFFECT_STATUS_LABELS[workbench.subject.currentEffectStatusCode] || workbench.subject.currentEffectStatusCode} · ${PROCESS_STATUS_LABELS[workbench.subject.processStatusCode] || workbench.subject.processStatusCode}` : '尚未提交' }}
            </span>
          </div>
          <p v-if="workbench.subject" class="muted" style="font-size: 12px">
            引用 {{ workbench.subject.submissionRef }} · v{{ workbench.subject.version }}
            <template v-if="workbench.subject.decisionCode"> · 上次结论：{{ DECISION_LABELS[workbench.subject.decisionCode] || workbench.subject.decisionCode }}</template>
          </p>
          <template v-if="subjectReviewable && subjectForm.enabled">
            <div class="stack-form" style="gap: 10px">
              <div class="field">
                <label for="wb-sub-conclusion">审核结论</label>
                <select id="wb-sub-conclusion" v-model="subjectForm.conclusionCode">
                  <option value="APPROVED" :disabled="registrationBlocked">通过（若无争议注册待确认将同步确认建档）</option>
                  <option value="CORRECTION_REQUIRED">要求补正（打回主体材料补传）</option>
                  <option value="REJECTED">不通过</option>
                </select>
              </div>
              <div class="field">
                <label for="wb-sub-reason">人工核实依据与结论说明 *</label>
                <textarea id="wb-sub-reason" v-model.trim="subjectForm.reasonSummary" maxlength="1000" placeholder="例如：已核对营业执照原件与填报主体信息一致，确认通过"></textarea>
              </div>
              <template v-if="subjectForm.conclusionCode === 'CORRECTION_REQUIRED'">
                <div class="field">
                  <label for="wb-sub-scope">主体补正要求范围 *</label>
                  <input id="wb-sub-scope" v-model.trim="subjectForm.correctionScope" maxlength="1000" placeholder="说明需要补传或修改的证照与字段" />
                </div>
                <div class="field">
                  <label for="wb-sub-due">补正截止时间 *</label>
                  <div class="toolbar">
                    <input id="wb-sub-due" v-model="subjectForm.rectificationDueAt" type="datetime-local" style="flex: 1" />
                    <button type="button" class="button secondary small" @click="setDueDays(subjectForm, 3)">+3天</button>
                    <button type="button" class="button secondary small" @click="setDueDays(subjectForm, 7)">+7天</button>
                  </div>
                </div>
              </template>
              <template v-if="subjectForm.conclusionCode === 'REJECTED'">
                <div class="field">
                  <label>正常更新不通过时原有效依据是否仍有效</label>
                  <select v-model="subjectForm.existingBasisStillValid">
                    <option :value="true">有效，保留原有效资格</option>
                    <option :value="false">无效，记录失效</option>
                  </select>
                </div>
              </template>
            </div>
          </template>
          <p v-else class="muted" style="font-size: 13px; margin-top: 8px">
            {{ subjectReviewable ? '本次不提交主体认证结论（勾选上方复选框可参与本次提交）。' : '当前主体认证不在待审状态。' }}
          </p>
        </div>

        <!-- 经营资质结论卡 -->
        <div class="stage-decision-card">
          <div class="stage-card-head">
            <label class="inline-check">
              <input v-model="qualForm.enabled" type="checkbox" :disabled="!qualReviewable" />
              <strong>经营资质认证结论</strong>
            </label>
            <span class="badge" :class="{ warning: workbench.qualification?.processStatusCode !== 'CLOSED' }">
              {{ workbench.qualification ? `${EFFECT_STATUS_LABELS[workbench.qualification.currentEffectStatusCode] || workbench.qualification.currentEffectStatusCode} · ${PROCESS_STATUS_LABELS[workbench.qualification.processStatusCode] || workbench.qualification.processStatusCode}` : '尚未提交' }}
            </span>
          </div>
          <p v-if="workbench.qualification" class="muted" style="font-size: 12px">
            引用 {{ workbench.qualification.submissionRef }} · v{{ workbench.qualification.version }}
            <template v-if="workbench.qualification.subjectApplicabilityGateCode && workbench.qualification.subjectApplicabilityGateCode !== 'CLEAR'">
              · 适用门禁：<strong>{{ workbench.qualification.subjectApplicabilityGateCode }}</strong>
            </template>
          </p>
          <template v-if="qualReviewable && qualForm.enabled">
            <div class="stack-form" style="gap: 10px">
              <div class="field">
                <label for="wb-qual-conclusion">审核结论</label>
                <select id="wb-qual-conclusion" v-model="qualForm.conclusionCode">
                  <option value="APPROVED" :disabled="!subjectWillBeValid || registrationBlocked">
                    通过{{ !subjectWillBeValid ? '（须先通过主体认证）' : '' }}
                  </option>
                  <option value="CORRECTION_REQUIRED">要求补正（仅打回经营资质补传，不影响主体）</option>
                  <option value="REJECTED">不通过</option>
                </select>
              </div>
              <div v-if="qualForm.conclusionCode === 'APPROVED' && workbench.merchantTypeCode === 'FIXED_FOOD_MERCHANT'" class="field">
                <label class="inline-check">
                  <input v-model="qualForm.exemptFixedLicenses" type="checkbox" />
                  经人工核实，该固定商户依法免于提供食品经营许可证 / 预包装备案（按最小经营资质摘要通过）
                </label>
              </div>
              <div class="field">
                <label for="wb-qual-reason">人工核实依据与结论说明 *</label>
                <textarea id="wb-qual-reason" v-model.trim="qualForm.reasonSummary" maxlength="1000" placeholder="例如：已核对食品经营许可证在有效期内，范围符合要求"></textarea>
              </div>
              <template v-if="qualForm.conclusionCode === 'CORRECTION_REQUIRED'">
                <div class="field">
                  <label for="wb-qual-scope">经营资质补正要求范围 *</label>
                  <input id="wb-qual-scope" v-model.trim="qualForm.correctionScope" maxlength="1000" placeholder="说明需补传或修改的经营资质材料" />
                </div>
                <div class="field">
                  <label for="wb-qual-due">补正截止时间 *</label>
                  <div class="toolbar">
                    <input id="wb-qual-due" v-model="qualForm.rectificationDueAt" type="datetime-local" style="flex: 1" />
                    <button type="button" class="button secondary small" @click="setDueDays(qualForm, 3)">+3天</button>
                    <button type="button" class="button secondary small" @click="setDueDays(qualForm, 7)">+7天</button>
                  </div>
                </div>
              </template>
              <template v-if="qualForm.conclusionCode === 'REJECTED'">
                <div class="field">
                  <label>正常更新不通过时原有效依据是否仍有效</label>
                  <select v-model="qualForm.existingBasisStillValid">
                    <option :value="true">有效，保留原有效资格</option>
                    <option :value="false">无效，记录失效</option>
                  </select>
                </div>
              </template>
            </div>
          </template>
          <p v-else class="muted" style="font-size: 13px; margin-top: 8px">
            {{ qualReviewable ? '本次不提交经营资质结论（勾选上方复选框可参与本次提交）。' : '当前经营资质不在待审状态或因主体失效暂停。' }}
          </p>
        </div>
      </div>

      <div class="form-actions" style="margin-top: 16px">
        <button
          type="button"
          class="button teal"
          :disabled="busy || !workbench.reviewerDutyActive || (!subjectForm.enabled && !qualForm.enabled)"
          @click="submitDecisions"
        >
          {{ busy ? '正在提交审核结论…' : '一次性提交所选审核结论' }}
        </button>
      </div>
    </div>

    <p v-else-if="isAdmin" class="info-banner" style="margin-top: 16px">
      当前为平台管理员只读核查视角。商户主体与经营资质认证结论由平台认证审核员独立作出，平台管理员仅负责注册异常/归属争议治理与人员调度。
    </p>
  </section>
</template>

<style scoped>
.workbench-top {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--line);
  margin-bottom: 16px;
}
.workbench-assign-box {
  display: grid;
  gap: 8px;
  justify-items: end;
}
.assign-meta, .assign-transfer {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.assign-transfer select, .assign-transfer input {
  min-height: 34px;
  padding: 5px 10px;
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  font-size: 12px;
}
.dispute-panel {
  padding: 16px;
  margin-bottom: 16px;
  border: 1px solid #efc7c4;
  border-radius: 12px;
  background: var(--danger-soft);
}
.workbench-split {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr);
  gap: 18px;
  align-items: start;
}
.viewer-column, .compare-column {
  min-width: 0;
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: #fafcfd;
}
.panel-title-bar {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.panel-title-bar h3 { margin: 0; font-size: 16px; }
.zoom-label { font-size: 12px; font-weight: 700; color: var(--navy); min-width: 42px; text-align: center; }
.file-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
.file-tab {
  display: grid;
  text-align: left;
  padding: 7px 10px;
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  background: white;
  font-size: 12px;
}
.file-tab.active {
  border-color: var(--teal);
  background: var(--teal-soft);
}
.file-tab span { color: var(--muted); font-size: 10px; font-weight: 700; }
.file-tab strong { color: var(--navy); }
.viewer-stage {
  min-height: 380px;
  max-height: 540px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #1c242d;
  overflow: auto;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 8px;
}
.img-viewport {
  padding: 20px;
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 100%;
  min-height: 360px;
}
.cert-image {
  max-width: 100%;
  max-height: 480px;
  transition: transform 0.15s ease;
  transform-origin: center center;
  border-radius: 4px;
  background: white;
}
.pdf-frame { width: 100%; height: 500px; border: 0; background: white; }
.compare-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12.5px;
  background: white;
  border-radius: 8px;
  overflow: hidden;
}
.compare-table th, .compare-table td {
  padding: 9px 10px;
  border-bottom: 1px solid var(--line);
  text-align: left;
  vertical-align: top;
  overflow-wrap: anywhere;
}
.compare-table th { color: var(--muted); font-size: 11px; background: var(--paper); }
.compare-table tr.row-mismatch { background: #fff3f2; }
.compare-table tr.row-match { background: #f4fbf8; }
.stage-tag { display: block; font-size: 10px; color: var(--muted); }
.ai-tasks-block { margin-top: 16px; }
.ai-tasks-block h4 { margin: 0 0 8px; font-size: 14px; color: var(--navy); }
.ai-task-card {
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: white;
  margin-bottom: 10px;
}
.ai-task-head { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 8px; align-items: center; }
.ai-fix-form {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--line-strong);
}
.raw-details { margin-top: 14px; font-size: 13px; }
.raw-details summary { cursor: pointer; font-weight: 700; color: var(--navy); }
.mat-detail-box {
  margin-top: 8px;
  padding: 10px;
  border-radius: 8px;
  background: white;
  border: 1px solid var(--line);
}
.decision-bar {
  margin-top: 20px;
  padding-top: 18px;
  border-top: 2px solid var(--line);
}
.reason-chips-box {
  padding: 12px;
  border-radius: 10px;
  background: var(--paper);
  margin-bottom: 16px;
}
.reason-chips-row { display: grid; gap: 6px; margin-top: 8px; }
.chip-pair {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}
.chip-text { flex: 1; min-width: 220px; color: var(--ink); }
.chip-btn {
  padding: 3px 8px;
  border-radius: 999px;
  border: 1px solid var(--line-strong);
  background: white;
  color: var(--navy);
  font-size: 11px;
  font-weight: 700;
}
.chip-btn:hover { border-color: var(--teal); color: var(--teal); }
.stage-decision-card {
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: #fafcfd;
}
.stage-card-head {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.inline-check { display: inline-flex; align-items: center; gap: 8px; font-size: 13px; cursor: pointer; }
.inline-check input { width: auto; min-height: auto; }
@media (max-width: 1040px) {
  .workbench-split { grid-template-columns: 1fr; }
  .workbench-assign-box { justify-items: start; }
}
</style>
