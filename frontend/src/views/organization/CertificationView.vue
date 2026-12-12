<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageControls from '../../components/PageControls.vue'
import { decideOrganizerCertification, getOrganizerCertification, getOrganizerCertificationHistory, invalidateOrganizerCertification, listOrganizers, readOrganizerMaterial, submitOrganizerCertification } from '../../api/organization.js'
import { navigate } from '../../router/index.js'
import { authState } from '../../stores/auth.js'
import { errorText, formatDate, toIso } from '../../shared/view.js'

const props = defineProps({ route: { type: Object, required: true } })
const isPlatform = computed(() => authState.context?.role === 'PLATFORM_ADMIN')
const isOrganizer = computed(() => authState.context?.role === 'ORGANIZER_ADMIN')
const organizerRef = computed(() => props.route.organizerRef || '')
const certification = ref(null)
const page = ref({ records: [], pageNum: 1, pageSize: 20, pages: 0, total: 0 })
const history = ref({ records: [], pageNum: 1, pageSize: 20, pages: 0, total: 0 })
const loading = ref(false)
const saving = ref(false)
const error = ref(null)
const success = ref('')
const filters = reactive({ certificationStatus: '', processKind: '', processStatus: '' })
const submission = reactive({ kind: 'FIRST', correctionNote: '', delegated: false })
const materials = reactive([
  { code: 'MAT-ORG-001', name: '企业营业执照', file: null, facts: { registrationSubject: '企业法人', unifiedSocialCreditCode: '', organizationName: '', legalRepresentative: '', registrationStatus: '' } },
  { code: 'MAT-ORG-002', name: '基本信息与联系人声明', file: null, facts: { platformContactPerson: '', platformContactMethod: '' } },
  { code: 'MAT-ORG-003', name: '经办授权与关系证明', file: null, facts: { authorizedPerson: '', authorizationScope: '', authorizationTerm: '' } },
])
const labels = { registrationSubject: '主体类型', unifiedSocialCreditCode: '统一社会信用代码', organizationName: '组织名称', legalRepresentative: '法定代表人', registrationStatus: '登记状态', platformContactPerson: '联系人', platformContactMethod: '联系方式', authorizedPerson: '经办人', authorizationScope: '授权范围', authorizationTerm: '授权期限' }
const decision = reactive({ decisionCode: 'CORRECTION_REQUIRED', reason: '', validFrom: '', validUntil: '' })
const invalidation = reactive({ reasonCode: 'INVALIDATED', reason: '', occurredAt: '' })

async function load(pageNum = 1) {
  loading.value = true
  error.value = null
  certification.value = null
  try {
    if (!organizerRef.value) page.value = await listOrganizers({ ...filters, pageNum })
    else {
      certification.value = await getOrganizerCertification(organizerRef.value)
      await loadHistory()
    }
  } catch (caught) { error.value = caught }
  finally { loading.value = false }
}

async function loadHistory(pageNum = 1) {
  try { history.value = await getOrganizerCertificationHistory(organizerRef.value, { pageNum }) }
  catch (caught) { error.value = caught; history.value = { records: [], pageNum: 1, pages: 0, total: 0 } }
}

async function save(action) {
  saving.value = true
  error.value = null
  success.value = ''
  try {
    certification.value = await action()
    success.value = '服务端已记录本次操作。认证结论与组织管理员授权分别办理。'
    await loadHistory()
  } catch (caught) { error.value = caught }
  finally { saving.value = false }
}

function submit() {
  save(async () => {
    const body = new FormData()
    body.append('expectedVersion', certification.value.version)
    body.append('correctionNote', submission.correctionNote)
    if (submission.kind === 'CORRECTION') body.append('sourceCaseRef', certification.value.currentCaseRef)
    const selected = materials.filter((item) => item.code !== 'MAT-ORG-003' || submission.delegated)
    selected.forEach((item, index) => {
      if (!item.file) throw new Error(`请上传${item.name}。`)
      if (!['image/png', 'image/jpeg', 'application/pdf'].includes(item.file.type) || item.file.size > 10 * 1024 * 1024 || item.file.size === 0) throw new Error('材料仅支持 10MiB 以内的 PDF、PNG、JPEG。')
      body.append(`materials[${index}].materialCode`, item.code)
      body.append(`materials[${index}].file`, item.file)
      body.append(`materials[${index}].structuredFactsJson`, JSON.stringify(Object.fromEntries(Object.entries(item.facts).filter(([, value]) => value !== ''))))
    })
    return submitOrganizerCertification(organizerRef.value, submission.kind, body)
  })
}

function decide() {
  save(() => decideOrganizerCertification(organizerRef.value, {
    caseRef: certification.value.currentCaseRef, expectedVersion: certification.value.version,
    decisionCode: decision.decisionCode, reason: decision.reason,
    ...(decision.decisionCode === 'APPROVED' ? { validFrom: toIso(decision.validFrom), validUntil: toIso(decision.validUntil) } : {}),
  }))
}

function invalidate() {
  save(() => invalidateOrganizerCertification(organizerRef.value, { ...invalidation, occurredAt: toIso(invalidation.occurredAt), expectedVersion: certification.value.version }))
}

async function download(material) {
  saving.value = true
  error.value = null
  try {
    const blob = await readOrganizerMaterial(organizerRef.value, material.materialRef)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = material.materialRef
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
    success.value = '原件已由服务端授权读取并留存访问审计。'
  } catch (caught) { error.value = caught }
  finally { saving.value = false }
}

onMounted(() => load())
</script>

<template>
  <div class="page-heading"><div><h1>主办组织主体认证</h1><p>仅限企业法人。正常更新期间保留原有效资格；重新认证期间资格不可用。</p></div><button class="button secondary" :disabled="loading || saving" @click="load()">刷新</button></div>
  <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>
  <div v-if="success" class="success-banner" role="status">{{ success }}</div>
  <template v-if="!organizerRef && isPlatform">
    <form class="card form-grid" @submit.prevent="load()">
      <div class="field"><label for="org-effect">当前效力</label><select id="org-effect" v-model="filters.certificationStatus"><option value="">全部</option><option v-for="status in ['NOT_SUBMITTED','APPROVED_VALID','REJECTED','EXPIRED','INVALIDATED','REVOKED']" :key="status">{{ status }}</option></select></div>
      <div class="field"><label for="org-process">处理进度</label><select id="org-process" v-model="filters.processStatus"><option value="">全部</option><option v-for="status in ['IN_REVIEW','CORRECTION_REQUIRED','CLOSED']" :key="status">{{ status }}</option></select></div>
      <button class="button teal" :disabled="loading">筛选组织</button>
    </form>
    <section class="card"><h2>组织认证治理</h2><div v-if="!page.records.length" class="empty-state">暂无可见组织。</div><div v-for="item in page.records" :key="item.organizerRef" class="card-header"><div><h3>{{ item.displayName }}</h3><span class="badge">{{ item.currentEffectStatus }}</span> <span class="muted">{{ item.processKind }} / {{ item.processStatus }}</span></div><button class="button secondary" @click="navigate(`/organizers/${item.organizerRef}/certification`)">查看认证</button></div><PageControls :page="page" :loading="loading" @change="load" /></section>
  </template>
  <template v-if="certification">
    <section class="card"><h2>当前认证</h2><p class="code-value">{{ organizerRef }}</p><dl class="definition-list"><dt>当前效力</dt><dd>{{ certification.currentEffectStatus }}</dd><dt>处理类型 / 进度</dt><dd>{{ certification.processKind }} / {{ certification.processStatus }}</dd><dt>有效区间</dt><dd>{{ formatDate(certification.currentValidFrom) }} 至 {{ formatDate(certification.currentValidUntil) }}</dd><dt>版本</dt><dd>{{ certification.version }}</dd><dt>当前案件</dt><dd>{{ certification.currentCaseRef || '未提交' }}</dd></dl><p v-if="certification.demoData" class="info-banner">非官方演示数据，不代表官方验真。</p><p class="info-banner">认证通过不会自动授予主办方管理员权限，授权单独办理。</p></section>
    <section v-if="isOrganizer" class="card"><h2>提交认证材料</h2>
      <form class="stack-form" @submit.prevent="submit">
        <div class="field"><label for="org-kind">提交类型</label><select id="org-kind" v-model="submission.kind"><option value="FIRST">首次认证</option><option value="CORRECTION">补正</option><option value="NORMAL_UPDATE">正常更新（原有效资格继续有效）</option><option value="REAUTHENTICATION">重新认证（资格不可用）</option></select></div>
        <label><input v-model="submission.delegated" type="checkbox" /> 非法定代表人办理，需要经办授权与关系证明</label>
        <template v-for="item in materials" :key="item.code"><fieldset v-if="item.code !== 'MAT-ORG-003' || submission.delegated" class="card"><legend>{{ item.name }} · {{ item.code }}</legend><div class="form-grid"><div v-for="(_, key) in item.facts" :key="key" class="field"><label :for="`${item.code}-${key}`">{{ labels[key] }}</label><input :id="`${item.code}-${key}`" v-model.trim="item.facts[key]" :readonly="key === 'registrationSubject'" maxlength="500" /></div><div class="field wide"><label :for="`${item.code}-file`">材料原件（PDF / PNG / JPEG，最大 10MiB）</label><input :id="`${item.code}-file`" type="file" accept="application/pdf,image/png,image/jpeg" required @change="item.file = $event.target.files[0]" /></div></div></fieldset></template>
        <div class="field"><label for="org-note">补正或更新说明</label><textarea id="org-note" v-model.trim="submission.correctionNote" maxlength="2000"></textarea></div>
        <button class="button teal" :disabled="saving || loading">{{ saving ? '提交中…' : '提交认证' }}</button>
      </form>
    </section>
    <section v-if="isPlatform && certification.currentCaseRef" class="card"><h2>平台管理员人工结论</h2><form class="form-grid" @submit.prevent="decide"><div class="field"><label for="org-decision">结论</label><select id="org-decision" v-model="decision.decisionCode"><option value="CORRECTION_REQUIRED">需要补正</option><option value="APPROVED">通过</option><option value="REJECTED">不通过</option></select></div><template v-if="decision.decisionCode === 'APPROVED'"><div class="field"><label for="org-valid-from">有效起始时间</label><input id="org-valid-from" v-model="decision.validFrom" type="datetime-local" required /></div><div class="field"><label for="org-valid-until">有效截止时间（可空）</label><input id="org-valid-until" v-model="decision.validUntil" type="datetime-local" /></div></template><div class="field wide"><label for="org-reason">人工结论理由</label><textarea id="org-reason" v-model.trim="decision.reason" required maxlength="2000"></textarea></div><button class="button teal" :disabled="saving || loading">保存人工结论</button></form></section>
    <section v-if="isPlatform && certification.currentEffectStatus === 'APPROVED_VALID'" class="card"><h2>认证失效治理</h2><form class="form-grid" @submit.prevent="invalidate"><div class="field"><label for="org-invalidation">失效原因</label><select id="org-invalidation" v-model="invalidation.reasonCode"><option v-for="reason in ['INVALIDATED','EXPIRED','WITHDRAWN','REVOKED','SUBSTANTIVE_CHANGE']" :key="reason">{{ reason }}</option></select></div><div class="field"><label for="org-occurred">发生时间（可空）</label><input id="org-occurred" v-model="invalidation.occurredAt" type="datetime-local" /></div><div class="field wide"><label for="org-invalidation-reason">事实说明</label><textarea id="org-invalidation-reason" v-model.trim="invalidation.reason" required maxlength="2000"></textarea></div><button class="button danger" :disabled="saving || loading">记录失效事实</button></form></section>
    <section class="card"><h2>认证材料与受控原件</h2><p>原件通过独立授权接口读取，服务端留存审计。</p><div v-for="item in certification.materials" :key="item.materialRef" class="card-header"><div>{{ item.materialCode }}<small class="code-value"> · {{ item.materialRef }}</small></div><button v-if="item.objectRef" class="button secondary small" :disabled="saving" @click="download(item)">授权下载原件</button></div></section>
    <section class="card"><h2>认证历史</h2><div v-for="item in history.records" :key="item.historyRef" class="card-header"><div>{{ item.fromEffectStatus }} → {{ item.toEffectStatus }}<p>{{ item.reason }} · {{ formatDate(item.occurredAt) }}</p><small class="code-value">审计：{{ item.auditRef }}</small></div></div><PageControls :page="history" :loading="loading || saving" @change="loadHistory" /></section>
  </template>
</template>
