<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ocrPrefillOnboarding, submitMerchantOnboarding, uploadCertificationFile } from '../api/merchant.js'
import { MERCHANT_TYPE_LABELS } from '../shared/certification.js'
import { errorText, formatDate } from '../shared/view.js'

const props = defineProps({
  status: { type: Object, default: null },
  stageOnly: { type: String, default: '' }, // '' = 首次一站式入驻；'subject' | 'qualification' = 单项补正/补充
})
const emit = defineEmits(['submitted', 'cancel'])

const isFirstOnboarding = computed(() => !props.stageOnly && !props.status?.merchantRef)
const step = ref(1)
const busy = ref(false)
const ocrBusy = reactive({ subject: false, qualification: false, stall: false })
const ocrHint = reactive({ subject: '', qualification: '', stall: '' })
const error = ref(null)

const form = reactive({
  merchantTypeCode: props.status?.merchantTypeCode || 'FIXED_FOOD_MERCHANT',
  individual: false,
  agencyProofRequired: false,
  // 固定商户主体字段
  subjectName: props.status?.registrationIdentitySummary || '',
  identityCode: '',
  holder: '',
  address: '',
  subjectScope: '',
  subjectValidity: '',
  subjectAuthority: '',
  subjectFileRef: '',
  subjectFileName: '',
  agencyFileRef: '',
  agencyFileName: '',
  agencySummary: '',
  // 固定商户经营资质字段
  exemptLicenses: false,
  licenseCodes: ['MAT-FQ-001'],
  fqFiles: {
    'MAT-FQ-001': { fileRef: '', fileName: '', summary: '' },
    'MAT-FQ-002': { fileRef: '', fileName: '', summary: '' },
    'MAT-FQ-003': { fileRef: '', fileName: '', summary: '' },
  },
  licenseNumber: '',
  licenseValidity: '',
  licenseAuthority: '',
  minimumQualificationSummary: '',
  // 浙江食品摊贩字段
  stallName: props.status?.registrationIdentitySummary || '',
  stallCardNo: '',
  stallHolder: '',
  stallIdentityCheck: '经营者实名身份核验通过（系统不收取身份证原件）',
  stallAuthority: '',
  stallLocationTime: '',
  stallScopeValidity: '',
  stallFileRef: '',
  stallFileName: '',
  // 补正/更新说明
  correctionNote: '',
})

function hydrateSavedFields() {
  if (!props.status) return
  if (props.status.merchantTypeCode) form.merchantTypeCode = props.status.merchantTypeCode
  if (props.status.registrationIdentitySummary) {
    form.subjectName = props.status.registrationIdentitySummary
    form.stallName = props.status.registrationIdentitySummary
  }
  const subMats = props.status.subject?.materials || []
  const qualMats = props.status.qualification?.materials || []
  const subFields = Object.assign({}, ...subMats.map(m => m.structuredFields || {}))
  const qualFields = Object.assign({}, ...qualMats.map(m => m.structuredFields || {}))

  if (subMats.some(m => m.materialCode === 'MAT-FS-003')) form.individual = true
  if (subMats.some(m => ['MAT-FS-002', 'MAT-FS-004', 'MAT-VS-003'].includes(m.materialCode))) {
    form.agencyProofRequired = true
  }
  if (subFields.FS_NAME_SUMMARY) form.subjectName = subFields.FS_NAME_SUMMARY
  if (subFields.FS_IDENTITY_CODE_SUMMARY) form.identityCode = subFields.FS_IDENTITY_CODE_SUMMARY
  if (subFields.FS_LEGAL_REPRESENTATIVE_SUMMARY || subFields.FS_OPERATOR_SUMMARY) {
    form.holder = subFields.FS_LEGAL_REPRESENTATIVE_SUMMARY || subFields.FS_OPERATOR_SUMMARY
  }
  if (subFields.FS_ADDRESS_SUMMARY) form.address = subFields.FS_ADDRESS_SUMMARY
  if (subFields.FS_BUSINESS_SCOPE_SUMMARY) form.subjectScope = subFields.FS_BUSINESS_SCOPE_SUMMARY
  if (subFields.FS_REGISTRATION_STATUS) form.subjectValidity = subFields.FS_REGISTRATION_STATUS
  if (subFields.FS_ISSUING_AUTHORITY_SUMMARY) form.subjectAuthority = subFields.FS_ISSUING_AUTHORITY_SUMMARY
  if (subFields.FS_AGENCY_RELATION_SUMMARY || subFields.VS_AGENCY_RELATION_SUMMARY) {
    form.agencySummary = subFields.FS_AGENCY_RELATION_SUMMARY || subFields.VS_AGENCY_RELATION_SUMMARY
  }
  if (subFields.VS_HOLDER_SUMMARY) form.stallHolder = subFields.VS_HOLDER_SUMMARY
  if (subFields.VS_IDENTITY_CHECK_RESULT) form.stallIdentityCheck = subFields.VS_IDENTITY_CHECK_RESULT
  if (subFields.VQ_DOCUMENT_NUMBER_SUMMARY) form.stallCardNo = subFields.VQ_DOCUMENT_NUMBER_SUMMARY
  if (subFields.VQ_ISSUING_AUTHORITY_SUMMARY) form.stallAuthority = subFields.VQ_ISSUING_AUTHORITY_SUMMARY

  const existingLicenseCodes = qualMats
    .filter(m => ['MAT-FQ-001', 'MAT-FQ-002', 'MAT-FQ-003'].includes(m.materialCode) && m.applicabilityCode !== 'NOT_APPLICABLE')
    .map(m => m.materialCode)
  if (existingLicenseCodes.length) {
    form.licenseCodes = existingLicenseCodes
    form.exemptLicenses = false
  }
  if (qualFields.FQ_LICENSE_NUMBER_SUMMARY) form.licenseNumber = qualFields.FQ_LICENSE_NUMBER_SUMMARY
  if (qualFields.FQ_VALIDITY_SUMMARY) form.licenseValidity = qualFields.FQ_VALIDITY_SUMMARY
  if (qualFields.FQ_ISSUING_AUTHORITY_SUMMARY) form.licenseAuthority = qualFields.FQ_ISSUING_AUTHORITY_SUMMARY
  if (qualFields.FQ_MINIMUM_QUALIFICATION_SUMMARY) form.minimumQualificationSummary = qualFields.FQ_MINIMUM_QUALIFICATION_SUMMARY
  if (qualFields.VQ_LOCATION_TIME_JURISDICTION_SUMMARY) form.stallLocationTime = qualFields.VQ_LOCATION_TIME_JURISDICTION_SUMMARY
  if (qualFields.VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY) form.stallScopeValidity = qualFields.VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY
}

watch(() => [props.status, props.stageOnly], () => {
  hydrateSavedFields()
}, { immediate: true })

function formatValidityFromOcr(fields) {
  if (!fields) return ''
  if (fields.longTerm) return '长期'
  if (fields.validFrom && fields.validUntil) return `${fields.validFrom} 至 ${fields.validUntil}`
  return fields.validUntil || fields.validFrom || ''
}

async function handleCertificateUpload(kind, event) {
  const file = event.target.files?.[0]
  if (!file) return
  error.value = null
  const ocrKey = kind === 'BUSINESS_LICENSE' ? 'subject' : kind === 'FOOD_BUSINESS_LICENSE' ? 'qualification' : 'stall'
  ocrBusy[ocrKey] = true
  ocrHint[ocrKey] = '正在安全上传并自动识别证照文字…'
  try {
    const uploaded = await uploadCertificationFile(file)
    if (kind === 'BUSINESS_LICENSE') {
      form.subjectFileRef = uploaded.fileRef
      form.subjectFileName = file.name
    } else if (kind === 'FOOD_BUSINESS_LICENSE') {
      form.fqFiles['MAT-FQ-001'].fileRef = uploaded.fileRef
      form.fqFiles['MAT-FQ-001'].fileName = file.name
    } else if (kind === 'STALL_REGISTRATION_CARD') {
      form.stallFileRef = uploaded.fileRef
      form.stallFileName = file.name
    }
    try {
      const prefill = await ocrPrefillOnboarding({ fileRef: uploaded.fileRef, certificateType: kind })
      const f = prefill?.prefilledFields || {}
      if (kind === 'BUSINESS_LICENSE') {
        if (f.name) form.subjectName = f.name
        if (f.documentNumber) form.identityCode = f.documentNumber
        if (f.holder) form.holder = f.holder
        if (f.address) form.address = f.address
        if (f.businessScope) form.subjectScope = f.businessScope
        const val = formatValidityFromOcr(f)
        if (val) form.subjectValidity = val
        if (f.issuingAuthority) form.subjectAuthority = f.issuingAuthority
      } else if (kind === 'FOOD_BUSINESS_LICENSE') {
        if (f.documentNumber) form.licenseNumber = f.documentNumber
        const val = formatValidityFromOcr(f)
        if (val) form.licenseValidity = val
        if (f.issuingAuthority) form.licenseAuthority = f.issuingAuthority
        if (f.businessScope) form.minimumQualificationSummary = f.businessScope
        if (f.name && !form.subjectName) form.subjectName = f.name
        form.fqFiles['MAT-FQ-001'].summary = [f.documentNumber, val, f.issuingAuthority].filter(Boolean).join(' / ')
      } else if (kind === 'STALL_REGISTRATION_CARD') {
        if (f.name) form.stallName = f.name
        if (f.documentNumber) form.stallCardNo = f.documentNumber
        if (f.holder) form.stallHolder = f.holder
        if (f.address) form.stallLocationTime = f.address
        const val = formatValidityFromOcr(f)
        if (f.businessScope || val) form.stallScopeValidity = [f.businessScope, val].filter(Boolean).join('；有效期：')
        if (f.issuingAuthority) form.stallAuthority = f.issuingAuthority
      }
      ocrHint[ocrKey] = prefill?.notice || '证照已上传，请核对下方表单信息。'
    } catch {
      ocrHint[ocrKey] = '证照已安全上传，自动识别暂未返回结果，请直接核对证面手工填写。'
    }
  } catch (caught) {
    error.value = caught
    ocrHint[ocrKey] = ''
  } finally {
    ocrBusy[ocrKey] = false
    event.target.value = ''
  }
}

async function handlePlainFileUpload(target, event) {
  const file = event.target.files?.[0]
  if (!file) return
  error.value = null
  busy.value = true
  try {
    const uploaded = await uploadCertificationFile(file)
    if (target === 'agency') {
      form.agencyFileRef = uploaded.fileRef
      form.agencyFileName = file.name
    } else if (form.fqFiles[target]) {
      form.fqFiles[target].fileRef = uploaded.fileRef
      form.fqFiles[target].fileName = file.name
    }
  } catch (caught) {
    error.value = caught
  } finally {
    busy.value = false
    event.target.value = ''
  }
}

function buildSubjectMaterials() {
  if (form.merchantTypeCode === 'FIXED_FOOD_MERCHANT') {
    if (!form.subjectFileRef) throw new Error('请先上传营业执照原件。')
    if (!form.subjectName.trim()) throw new Error('请核对并填写商户/主体名称。')
    const mainCode = form.individual ? 'MAT-FS-003' : 'MAT-FS-001'
    const fields = { FS_NAME_SUMMARY: form.subjectName.trim() }
    if (form.identityCode.trim()) fields.FS_IDENTITY_CODE_SUMMARY = form.identityCode.trim()
    if (form.holder.trim()) {
      fields[form.individual ? 'FS_OPERATOR_SUMMARY' : 'FS_LEGAL_REPRESENTATIVE_SUMMARY'] = form.holder.trim()
    }
    if (form.address.trim()) fields.FS_ADDRESS_SUMMARY = form.address.trim()
    if (form.subjectScope.trim()) fields.FS_BUSINESS_SCOPE_SUMMARY = form.subjectScope.trim()
    if (form.subjectValidity.trim()) fields.FS_REGISTRATION_STATUS = form.subjectValidity.trim()
    if (form.subjectAuthority.trim()) fields.FS_ISSUING_AUTHORITY_SUMMARY = form.subjectAuthority.trim()
    const materials = [{ materialCode: mainCode, fileRefs: [form.subjectFileRef], structuredFields: fields }]
    if (form.agencyProofRequired) {
      if (!form.agencyFileRef) throw new Error('选择委托经办时须上传经办授权证明原件。')
      materials.push({
        materialCode: form.individual ? 'MAT-FS-004' : 'MAT-FS-002',
        fileRefs: [form.agencyFileRef],
        ...(form.agencySummary.trim() ? { structuredFields: { FS_AGENCY_RELATION_SUMMARY: form.agencySummary.trim() } } : {}),
      })
    }
    return materials
  }

  // FOOD_STALL
  if (!form.stallFileRef) throw new Error('请先上传浙江食品摊贩登记卡原件。')
  if (!form.stallHolder.trim()) throw new Error('请填写持卡人/摊主姓名。')
  const cardFields = {
    VQ_REGISTRATION_CARD_SUMMARY: [form.stallName.trim(), form.stallCardNo.trim()].filter(Boolean).join(' · ') || '浙江食品摊贩登记卡',
  }
  if (form.stallCardNo.trim()) cardFields.VQ_DOCUMENT_NUMBER_SUMMARY = form.stallCardNo.trim()
  if (form.stallAuthority.trim()) cardFields.VQ_ISSUING_AUTHORITY_SUMMARY = form.stallAuthority.trim()
  const materials = [
    { materialCode: 'MAT-VS-001', structuredFields: { VS_IDENTITY_CHECK_RESULT: form.stallIdentityCheck.trim() || '经营者实名核验通过' } },
    { materialCode: 'MAT-VS-002', structuredFields: { VS_HOLDER_SUMMARY: form.stallHolder.trim() } },
    { materialCode: 'MAT-VQ-001', fileRefs: [form.stallFileRef], structuredFields: cardFields },
  ]
  if (form.agencyProofRequired) {
    if (!form.agencyFileRef) throw new Error('选择委托经办时须上传经办授权证明原件。')
    materials.push({
      materialCode: 'MAT-VS-003',
      fileRefs: [form.agencyFileRef],
      ...(form.agencySummary.trim() ? { structuredFields: { VS_AGENCY_RELATION_SUMMARY: form.agencySummary.trim() } } : {}),
    })
  }
  return materials
}

function buildQualificationMaterials() {
  if (form.merchantTypeCode === 'FIXED_FOOD_MERCHANT') {
    if (!form.minimumQualificationSummary.trim()) throw new Error('请填写主营食品项目与经营资质摘要。')
    const materials = []
    if (!form.exemptLicenses) {
      for (const code of form.licenseCodes) {
        const entry = form.fqFiles[code]
        if (!entry?.fileRef) {
          throw new Error(`请上传已勾选的 ${code === 'MAT-FQ-001' ? '食品经营许可证' : code === 'MAT-FQ-002' ? '预包装食品备案凭证' : '其他适用经营许可'} 原件。`)
        }
        const fieldKey = code === 'MAT-FQ-001' ? 'FQ_FOOD_LICENSE_SUMMARY'
          : code === 'MAT-FQ-002' ? 'FQ_PREPACKAGED_FOOD_FILING_SUMMARY' : 'FQ_OTHER_PERMIT_SUMMARY'
        const structured = {}
        const summaryText = entry.summary.trim() || [form.licenseNumber.trim(), form.licenseValidity.trim()].filter(Boolean).join(' / ')
        if (summaryText) structured[fieldKey] = summaryText
        if (code === 'MAT-FQ-001') {
          if (form.licenseNumber.trim()) structured.FQ_LICENSE_NUMBER_SUMMARY = form.licenseNumber.trim()
          if (form.licenseValidity.trim()) structured.FQ_VALIDITY_SUMMARY = form.licenseValidity.trim()
          if (form.licenseAuthority.trim()) structured.FQ_ISSUING_AUTHORITY_SUMMARY = form.licenseAuthority.trim()
        }
        materials.push({
          materialCode: code,
          fileRefs: [entry.fileRef],
          ...(Object.keys(structured).length ? { structuredFields: structured } : {}),
        })
      }
    }
    const minFields = { FQ_MINIMUM_QUALIFICATION_SUMMARY: form.minimumQualificationSummary.trim() }
    if (form.licenseNumber.trim()) minFields.FQ_LICENSE_NUMBER_SUMMARY = form.licenseNumber.trim()
    if (form.licenseValidity.trim()) minFields.FQ_VALIDITY_SUMMARY = form.licenseValidity.trim()
    if (form.licenseAuthority.trim()) minFields.FQ_ISSUING_AUTHORITY_SUMMARY = form.licenseAuthority.trim()
    minFields.FQ_BUSINESS_SCOPE_SUMMARY = form.minimumQualificationSummary.trim()
    materials.push({ materialCode: 'MAT-FQ-004', structuredFields: minFields })
    return materials
  }

  // FOOD_STALL
  if (!form.stallFileRef) throw new Error('请上传浙江食品摊贩登记卡原件。')
  if (!form.stallLocationTime.trim()) throw new Error('请填写核准经营地点、时段与属地。')
  if (!form.stallScopeValidity.trim()) throw new Error('请填写核准经营范围与登记卡有效期。')
  const cardFields = {
    VQ_REGISTRATION_CARD_SUMMARY: [form.stallName.trim(), form.stallCardNo.trim()].filter(Boolean).join(' · ') || '浙江食品摊贩登记卡',
  }
  if (form.stallCardNo.trim()) cardFields.VQ_DOCUMENT_NUMBER_SUMMARY = form.stallCardNo.trim()
  if (form.stallAuthority.trim()) cardFields.VQ_ISSUING_AUTHORITY_SUMMARY = form.stallAuthority.trim()
  return [
    { materialCode: 'MAT-VQ-001', fileRefs: [form.stallFileRef], structuredFields: cardFields },
    { materialCode: 'MAT-VQ-002', structuredFields: { VQ_LOCATION_TIME_JURISDICTION_SUMMARY: form.stallLocationTime.trim() } },
    { materialCode: 'MAT-VQ-003', structuredFields: { VQ_BUSINESS_SCOPE_VALIDITY_SUMMARY: form.stallScopeValidity.trim() } },
  ]
}

function goStep2() {
  error.value = null
  step.value = 2
}

function goStep3() {
  error.value = null
  try {
    if (form.merchantTypeCode === 'FIXED_FOOD_MERCHANT') {
      if (!form.subjectFileRef) throw new Error('请先上传营业执照原件。')
      if (!form.subjectName.trim() || !form.identityCode.trim()) {
        throw new Error('请确认商户名称与统一社会信用代码/证照号。')
      }
      buildSubjectMaterials()
      buildQualificationMaterials()
    } else {
      if (!form.stallFileRef) throw new Error('请先上传浙江食品摊贩登记卡原件。')
      if (!form.stallName.trim() || !form.stallCardNo.trim()) {
        throw new Error('请确认摊位名称与登记卡编号。')
      }
      buildSubjectMaterials()
      buildQualificationMaterials()
    }
    step.value = 3
  } catch (caught) {
    error.value = caught
  }
}

async function submitAll() {
  busy.value = true
  error.value = null
  try {
    const includeSubject = isFirstOnboarding.value || props.stageOnly === 'subject'
    const includeQualification = isFirstOnboarding.value || props.stageOnly === 'qualification'
    const identitySummary = form.merchantTypeCode === 'FIXED_FOOD_MERCHANT'
      ? form.subjectName.trim()
      : form.stallName.trim()
    const identityValue = form.merchantTypeCode === 'FIXED_FOOD_MERCHANT'
      ? form.identityCode.trim()
      : form.stallCardNo.trim()

    if (isFirstOnboarding.value && (!identitySummary || !identityValue)) {
      throw new Error('请填写完整的商户名称与证照识别号后再提交。')
    }

    const payload = {
      merchantTypeCode: form.merchantTypeCode,
      ...(identitySummary ? { identitySummary } : {}),
      ...(isFirstOnboarding.value ? { identityValue } : {}),
      ...(includeSubject ? { agencyProofRequired: form.agencyProofRequired, subjectMaterials: buildSubjectMaterials() } : {}),
      ...(includeQualification ? { qualificationMaterials: buildQualificationMaterials() } : {}),
      ...(form.correctionNote.trim() ? { correctionNote: form.correctionNote.trim() } : {}),
    }
    const result = await submitMerchantOnboarding(payload)
    emit('submitted', result)
  } catch (caught) {
    error.value = caught
  } finally {
    busy.value = false
  }
}

const stageCorrectionInfo = computed(() => {
  if (!props.stageOnly || !props.status?.[props.stageOnly]) return null
  const target = props.status[props.stageOnly]
  if (target.processStatusCode !== 'CORRECTION_REQUIRED') return null
  return {
    reason: target.decisionReason,
    scope: target.correctionScope,
    dueAt: target.rectificationDueAt,
  }
})
</script>

<template>
  <section class="card wizard-shell">
    <div class="card-header">
      <div>
        <span class="eyebrow">{{ isFirstOnboarding ? 'ONE-STOP ONBOARDING' : 'SINGLE-STAGE SUBMISSION' }}</span>
        <h2>
          {{ isFirstOnboarding
            ? '商户一站式入驻向导'
            : stageOnly === 'subject' ? '补正 / 提交主体认证材料' : '补正 / 提交经营资质认证材料' }}
        </h2>
        <p v-if="isFirstOnboarding">选择商户类型 → 拍照上传证照自动识别回填 → 核对后一次提交，平台审核员一页并行核验。</p>
        <p v-else>仅针对本项重新上传证照或修改字段，另一项已通过或审理中的进度不受影响。</p>
      </div>
      <button v-if="!isFirstOnboarding" type="button" class="button secondary small" @click="emit('cancel')">收起表单</button>
    </div>

    <div v-if="stageCorrectionInfo" class="error-banner" role="status">
      <strong>审核员打回补正说明：</strong>{{ stageCorrectionInfo.reason || '请按要求补充或重传材料' }}
      <template v-if="stageCorrectionInfo.scope"> · 补正范围：{{ stageCorrectionInfo.scope }}</template>
      <template v-if="stageCorrectionInfo.dueAt"> · 截止时间：{{ formatDate(stageCorrectionInfo.dueAt) }}</template>
    </div>

    <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>

    <!-- 首次入驻 3 步进度条 -->
    <div v-if="isFirstOnboarding" class="wizard-stepper">
      <button type="button" class="step-pill" :class="{ active: step === 1, done: step > 1 }" @click="step = 1">
        1. 选择商户类型
      </button>
      <button type="button" class="step-pill" :class="{ active: step === 2, done: step > 2 }" @click="step > 1 && (step = 2)">
        2. 上传证照并核对预填
      </button>
      <button type="button" class="step-pill" :class="{ active: step === 3 }" @click="step === 3 && (step = 3)">
        3. 确认并一次提交
      </button>
    </div>

    <!-- Step 1: 选类型（仅首次入驻显示） -->
    <div v-if="isFirstOnboarding && step === 1" class="stack-form">
      <div class="type-cards">
        <label class="type-card" :class="{ selected: form.merchantTypeCode === 'FIXED_FOOD_MERCHANT' }">
          <input v-model="form.merchantTypeCode" type="radio" value="FIXED_FOOD_MERCHANT" />
          <strong>固定经营食品商户</strong>
          <p>适用于有实体营业执照的企业或个体工商户（上传营业执照 + 食品经营许可证/预包装备案）。</p>
        </label>
        <label class="type-card" :class="{ selected: form.merchantTypeCode === 'FOOD_STALL' }">
          <input v-model="form.merchantTypeCode" type="radio" value="FOOD_STALL" />
          <strong>浙江食品摊贩</strong>
          <p>适用于持有浙江食品摊贩登记卡的流动/定点摊贩（上传一次摊贩登记卡即可，不收取身份证原件）。</p>
        </label>
      </div>

      <div class="form-grid">
        <div v-if="form.merchantTypeCode === 'FIXED_FOOD_MERCHANT'" class="field">
          <label for="wiz-entity-kind">营业执照主体类别</label>
          <select id="wiz-entity-kind" v-model="form.individual">
            <option :value="false">企业（有限公司 / 合伙企业等）</option>
            <option :value="true">个体工商户</option>
          </select>
        </div>
        <div class="field">
          <label for="wiz-agency">办理方式</label>
          <select id="wiz-agency" v-model="form.agencyProofRequired">
            <option :value="false">法定代表人 / 经营者本人办理</option>
            <option :value="true">委托他人经办（需上传授权证明）</option>
          </select>
        </div>
      </div>

      <div class="form-actions">
        <button type="button" class="button teal" @click="goStep2">下一步：上传证照自动识别</button>
      </div>
    </div>

    <!-- Step 2 或 单项补正表单 -->
    <div v-if="(isFirstOnboarding && step === 2) || !isFirstOnboarding" class="stack-form">
      <!-- 固定商户：主体证照与 OCR 预填 -->
      <div v-if="form.merchantTypeCode === 'FIXED_FOOD_MERCHANT' && (isFirstOnboarding || stageOnly === 'subject')" class="sub-panel">
        <h3>主体证照：{{ form.individual ? '个体工商户营业执照' : '企业营业执照' }}</h3>
        <div class="form-grid">
          <div class="field wide">
            <label for="wiz-bl-file">拍照或选择营业执照原件（PNG / JPG / PDF，上传后自动识别回填）</label>
            <input id="wiz-bl-file" type="file" accept="image/png,image/jpeg,application/pdf" :disabled="ocrBusy.subject || busy" @change="e => handleCertificateUpload('BUSINESS_LICENSE', e)" />
            <small v-if="form.subjectFileRef" class="upload-ok">已上传：{{ form.subjectFileName || form.subjectFileRef }}（{{ form.subjectFileRef }}）</small>
            <p v-if="ocrHint.subject" class="info-banner" style="margin: 8px 0 0">{{ ocrHint.subject }}</p>
          </div>
          <div v-if="!isFirstOnboarding" class="field">
            <label for="wiz-sub-entity-kind">营业执照类别</label>
            <select id="wiz-sub-entity-kind" v-model="form.individual">
              <option :value="false">企业</option>
              <option :value="true">个体工商户</option>
            </select>
          </div>
          <div v-if="!isFirstOnboarding" class="field">
            <label for="wiz-sub-agency">办理方式</label>
            <select id="wiz-sub-agency" v-model="form.agencyProofRequired">
              <option :value="false">本人办理</option>
              <option :value="true">委托经办（需授权证明）</option>
            </select>
          </div>
          <div class="field">
            <label for="wiz-subject-name">商户 / 企业名称 *</label>
            <input id="wiz-subject-name" v-model.trim="form.subjectName" required maxlength="500" placeholder="上传执照后自动预填，可核对修改" />
          </div>
          <div class="field">
            <label for="wiz-id-code">统一社会信用代码 / 证照号 *</label>
            <input id="wiz-id-code" v-model.trim="form.identityCode" :required="isFirstOnboarding" maxlength="255" placeholder="例如 91330100XXXXXXXXXX" />
          </div>
          <div class="field">
            <label for="wiz-holder">{{ form.individual ? '经营者姓名' : '法定代表人' }}</label>
            <input id="wiz-holder" v-model.trim="form.holder" maxlength="200" placeholder="自动预填或手工核对" />
          </div>
          <div class="field">
            <label for="wiz-validity">营业期限 / 有效期</label>
            <input id="wiz-validity" v-model.trim="form.subjectValidity" maxlength="200" placeholder="如：长期 或 2024-01-01 至 2034-01-01" />
          </div>
          <div class="field wide">
            <label for="wiz-address">经营场所 / 住所</label>
            <input id="wiz-address" v-model.trim="form.address" maxlength="500" placeholder="自动预填或手工核对" />
          </div>
          <div class="field wide">
            <label for="wiz-scope">营业执照经营范围</label>
            <textarea id="wiz-scope" v-model.trim="form.subjectScope" maxlength="1000" placeholder="请核对与营业执照一致的经营范围"></textarea>
          </div>
          <div class="field wide">
            <label for="wiz-authority">发证机关</label>
            <input id="wiz-authority" v-model.trim="form.subjectAuthority" maxlength="300" placeholder="如：杭州市西湖区市场监督管理局" />
          </div>
          <template v-if="form.agencyProofRequired">
            <div class="field">
              <label for="wiz-agency-file">经办授权证明原件 *</label>
              <input id="wiz-agency-file" type="file" accept="image/png,image/jpeg,application/pdf" :disabled="busy" @change="e => handlePlainFileUpload('agency', e)" />
              <small v-if="form.agencyFileRef" class="upload-ok">已上传：{{ form.agencyFileName || form.agencyFileRef }}</small>
            </div>
            <div class="field">
              <label for="wiz-agency-summary">经办关系说明</label>
              <input id="wiz-agency-summary" v-model.trim="form.agencySummary" maxlength="500" placeholder="经办人姓名及授权事项" />
            </div>
          </template>
        </div>
      </div>

      <!-- 固定商户：经营资质与 OCR 预填 -->
      <div v-if="form.merchantTypeCode === 'FIXED_FOOD_MERCHANT' && (isFirstOnboarding || stageOnly === 'qualification')" class="sub-panel">
        <h3>经营资质：食品经营许可 / 备案与经营项目</h3>
        <div class="form-grid">
          <div class="field wide">
            <label class="inline-check">
              <input v-model="form.exemptLicenses" type="checkbox" />
              依法无需办理食品经营许可证或预包装备案（如仅销售食用农产品，提交后由审核员人工核实确认）
            </label>
          </div>
          <template v-if="!form.exemptLicenses">
            <div class="field wide">
              <span>选择您实际持有的经营凭证（可多选）</span>
              <div class="toolbar" style="margin-top: 6px">
                <label class="inline-check"><input v-model="form.licenseCodes" type="checkbox" value="MAT-FQ-001" /> 食品经营许可证</label>
                <label class="inline-check"><input v-model="form.licenseCodes" type="checkbox" value="MAT-FQ-002" /> 仅销售预包装食品备案</label>
                <label class="inline-check"><input v-model="form.licenseCodes" type="checkbox" value="MAT-FQ-003" /> 其他依法适用经营许可</label>
              </div>
            </div>
            <div v-if="form.licenseCodes.includes('MAT-FQ-001')" class="field wide">
              <label for="wiz-fq1-file">拍照或选择食品经营许可证原件（上传后自动识别回填）*</label>
              <input id="wiz-fq1-file" type="file" accept="image/png,image/jpeg,application/pdf" :disabled="ocrBusy.qualification || busy" @change="e => handleCertificateUpload('FOOD_BUSINESS_LICENSE', e)" />
              <small v-if="form.fqFiles['MAT-FQ-001'].fileRef" class="upload-ok">已上传：{{ form.fqFiles['MAT-FQ-001'].fileName || form.fqFiles['MAT-FQ-001'].fileRef }}（{{ form.fqFiles['MAT-FQ-001'].fileRef }}）</small>
              <p v-if="ocrHint.qualification" class="info-banner" style="margin: 8px 0 0">{{ ocrHint.qualification }}</p>
            </div>
            <div v-if="form.licenseCodes.includes('MAT-FQ-002')" class="field">
              <label for="wiz-fq2-file">仅销售预包装食品备案原件 *</label>
              <input id="wiz-fq2-file" type="file" accept="image/png,image/jpeg,application/pdf" :disabled="busy" @change="e => handlePlainFileUpload('MAT-FQ-002', e)" />
              <small v-if="form.fqFiles['MAT-FQ-002'].fileRef" class="upload-ok">已上传：{{ form.fqFiles['MAT-FQ-002'].fileName || form.fqFiles['MAT-FQ-002'].fileRef }}</small>
            </div>
            <div v-if="form.licenseCodes.includes('MAT-FQ-003')" class="field">
              <label for="wiz-fq3-file">其他依法适用经营许可原件 *</label>
              <input id="wiz-fq3-file" type="file" accept="image/png,image/jpeg,application/pdf" :disabled="busy" @change="e => handlePlainFileUpload('MAT-FQ-003', e)" />
              <small v-if="form.fqFiles['MAT-FQ-003'].fileRef" class="upload-ok">已上传：{{ form.fqFiles['MAT-FQ-003'].fileName || form.fqFiles['MAT-FQ-003'].fileRef }}</small>
            </div>
            <div class="field">
              <label for="wiz-lic-no">许可证 / 备案编号</label>
              <input id="wiz-lic-no" v-model.trim="form.licenseNumber" maxlength="200" placeholder="上传许可证后自动预填，可核对修改" />
            </div>
            <div class="field">
              <label for="wiz-lic-val">许可有效期</label>
              <input id="wiz-lic-val" v-model.trim="form.licenseValidity" maxlength="200" placeholder="如：2024-05-01 至 2029-04-30" />
            </div>
            <div class="field wide">
              <label for="wiz-lic-auth">发证 / 备案机关</label>
              <input id="wiz-lic-auth" v-model.trim="form.licenseAuthority" maxlength="300" placeholder="自动预填或手工核对" />
            </div>
          </template>
          <div class="field wide">
            <label for="wiz-min-qual">主营食品项目与经营资质摘要 *</label>
            <textarea id="wiz-min-qual" v-model.trim="form.minimumQualificationSummary" required maxlength="1000" placeholder="例如：热食类食品制售、预包装食品销售（若依法免于许可请简述经营品类）"></textarea>
          </div>
        </div>
      </div>

      <!-- 浙江食品摊贩：登记卡上传一次 + 自动 OCR 预填 -->
      <div v-if="form.merchantTypeCode === 'FOOD_STALL'" class="sub-panel">
        <h3>浙江食品摊贩登记卡与经营信息</h3>
        <div class="form-grid">
          <div class="field wide">
            <label for="wiz-stall-file">拍照或选择浙江食品摊贩登记卡原件（一次上传同时用于主体与经营资质核验，上传后自动识别预填）*</label>
            <input id="wiz-stall-file" type="file" accept="image/png,image/jpeg,application/pdf" :disabled="ocrBusy.stall || busy" @change="e => handleCertificateUpload('STALL_REGISTRATION_CARD', e)" />
            <small v-if="form.stallFileRef" class="upload-ok">已上传：{{ form.stallFileName || form.stallFileRef }}（{{ form.stallFileRef }}）</small>
            <p v-if="ocrHint.stall" class="info-banner" style="margin: 8px 0 0">{{ ocrHint.stall }}</p>
          </div>
          <div class="field">
            <label for="wiz-stall-name">摊位名称 *</label>
            <input id="wiz-stall-name" v-model.trim="form.stallName" required maxlength="500" placeholder="如：老街手工葱包桧摊位" />
          </div>
          <div class="field">
            <label for="wiz-stall-no">摊贩登记卡编号 *</label>
            <input id="wiz-stall-no" v-model.trim="form.stallCardNo" :required="isFirstOnboarding" maxlength="255" placeholder="如：ZJ-TF-2026-0001" />
          </div>
          <div v-if="isFirstOnboarding || stageOnly === 'subject'" class="field">
            <label for="wiz-stall-holder">持卡人 / 摊主姓名 *</label>
            <input id="wiz-stall-holder" v-model.trim="form.stallHolder" required maxlength="200" />
          </div>
          <div v-if="isFirstOnboarding || stageOnly === 'subject'" class="field">
            <label for="wiz-stall-idcheck">经营者身份核验摘要（不收身份证原件）*</label>
            <input id="wiz-stall-idcheck" v-model.trim="form.stallIdentityCheck" required maxlength="500" />
          </div>
          <div class="field wide">
            <label for="wiz-stall-auth">发证街道 / 乡镇机关</label>
            <input id="wiz-stall-auth" v-model.trim="form.stallAuthority" maxlength="300" />
          </div>
          <div v-if="isFirstOnboarding || stageOnly === 'qualification'" class="field wide">
            <label for="wiz-stall-loc">核准经营地点、经营时段与属地街道 *</label>
            <textarea id="wiz-stall-loc" v-model.trim="form.stallLocationTime" required maxlength="1000" placeholder="如：杭州市西湖区文新街道指定摊区，每日 17:00-22:00"></textarea>
          </div>
          <div v-if="isFirstOnboarding || stageOnly === 'qualification'" class="field wide">
            <label for="wiz-stall-scope">核准经营食品范围与登记卡有效期 *</label>
            <textarea id="wiz-stall-scope" v-model.trim="form.stallScopeValidity" required maxlength="1000" placeholder="如：热食类小吃制售；有效期至 2027-12-31"></textarea>
          </div>
          <template v-if="form.agencyProofRequired && (isFirstOnboarding || stageOnly === 'subject')">
            <div class="field">
              <label for="wiz-stall-agency-file">经办授权证明原件 *</label>
              <input id="wiz-stall-agency-file" type="file" accept="image/png,image/jpeg,application/pdf" :disabled="busy" @change="e => handlePlainFileUpload('agency', e)" />
              <small v-if="form.agencyFileRef" class="upload-ok">已上传：{{ form.agencyFileName || form.agencyFileRef }}</small>
            </div>
            <div class="field">
              <label for="wiz-stall-agency-summary">经办关系说明</label>
              <input id="wiz-stall-agency-summary" v-model.trim="form.agencySummary" maxlength="500" />
            </div>
          </template>
        </div>
      </div>

      <div v-if="!isFirstOnboarding" class="field">
        <label for="wiz-correction-note">本次补正 / 更新说明（选填）</label>
        <input id="wiz-correction-note" v-model.trim="form.correctionNote" maxlength="1000" placeholder="例如：已重新拍摄清晰的食品经营许可证原件" />
      </div>

      <div class="form-actions">
        <template v-if="isFirstOnboarding">
          <button type="button" class="button secondary" :disabled="busy" @click="step = 1">上一步</button>
          <button type="button" class="button teal" :disabled="busy || ocrBusy.subject || ocrBusy.qualification || ocrBusy.stall" @click="goStep3">下一步：核对全部信息</button>
        </template>
        <template v-else>
          <button type="button" class="button teal" :disabled="busy || ocrBusy.subject || ocrBusy.qualification || ocrBusy.stall" @click="submitAll">
            {{ busy ? '正在提交…' : '提交本项材料' }}
          </button>
        </template>
      </div>
    </div>

    <!-- Step 3: 确认并一次提交（首次一站式入驻） -->
    <div v-if="isFirstOnboarding && step === 3" class="stack-form">
      <div class="sub-panel">
        <h3>请核对以下入驻信息，确认无误后一次提交</h3>
        <dl class="definition-list">
          <dt>商户类型</dt>
          <dd>{{ MERCHANT_TYPE_LABELS[form.merchantTypeCode] }}</dd>
          <dt>商户 / 摊位名称</dt>
          <dd>{{ form.merchantTypeCode === 'FIXED_FOOD_MERCHANT' ? form.subjectName : form.stallName }}</dd>
          <dt>证照识别号</dt>
          <dd>{{ form.merchantTypeCode === 'FIXED_FOOD_MERCHANT' ? form.identityCode : form.stallCardNo }}</dd>
          <dt>法定代表人 / 经营者</dt>
          <dd>{{ form.merchantTypeCode === 'FIXED_FOOD_MERCHANT' ? (form.holder || '未填写') : form.stallHolder }}</dd>
          <dt>主体证照原件</dt>
          <dd>{{ form.merchantTypeCode === 'FIXED_FOOD_MERCHANT' ? (form.subjectFileName || form.subjectFileRef) : (form.stallFileName || form.stallFileRef) }}</dd>
          <dt>经营资质摘要</dt>
          <dd>{{ form.merchantTypeCode === 'FIXED_FOOD_MERCHANT' ? form.minimumQualificationSummary : form.stallScopeValidity }}</dd>
        </dl>
      </div>
      <p class="muted">健康证属于后续具体活动报名阶段按需核对的材料，入驻阶段不收取；主体与经营资质分别记录审核效力，单证有误时可单独补正。</p>
      <div class="form-actions">
        <button type="button" class="button secondary" :disabled="busy" @click="step = 2">返回修改</button>
        <button type="button" class="button teal" :disabled="busy" @click="submitAll">
          {{ busy ? '正在提交入驻申请…' : '确认并一次提交入驻申请' }}
        </button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.wizard-stepper {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 20px;
}
.step-pill {
  padding: 8px 14px;
  border-radius: 999px;
  border: 1px solid var(--line-strong);
  background: var(--paper);
  color: var(--muted);
  font-size: 13px;
  font-weight: 700;
}
.step-pill.active {
  border-color: var(--teal);
  background: var(--teal);
  color: white;
}
.step-pill.done {
  border-color: #b8e2d5;
  background: #ecfaf5;
  color: #176a54;
}
.type-cards {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}
.type-card {
  display: block;
  padding: 16px;
  border: 2px solid var(--line);
  border-radius: 12px;
  cursor: pointer;
  background: var(--paper);
}
.type-card.selected {
  border-color: var(--teal);
  background: var(--teal-soft);
}
.type-card input { width: auto; margin-right: 8px; }
.type-card strong { color: var(--navy); font-size: 15px; }
.type-card p { margin: 8px 0 0; font-size: 13px; color: var(--muted); line-height: 1.55; }
.sub-panel {
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: #fafcfd;
}
.sub-panel h3 { margin-bottom: 12px; font-size: 15px; }
.upload-ok { color: #176a54; font-weight: 600; }
.inline-check { display: inline-flex; align-items: center; gap: 8px; font-size: 13px; color: var(--ink); font-weight: 600; cursor: pointer; }
.inline-check input { width: auto; min-height: auto; }
@media (max-width: 720px) {
  .type-cards { grid-template-columns: 1fr; }
}
</style>
