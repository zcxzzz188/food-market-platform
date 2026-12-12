<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageControls from '../../components/PageControls.vue'
import MerchantOnboardingGuide from '../../components/MerchantOnboardingGuide.vue'
import { createApplication, listApplications, getApplication, getApplicationHistory, commandApplication, uploadActivityFile, downloadActivityFile } from '../../api/admission.js'
import { merchantWithdrawApplicationConsent } from '../../api/closeout.js'
import { getMerchantCertifications, listMerchants } from '../../api/merchant.js'
import { authState } from '../../stores/auth.js'
import { navigate } from '../../router/index.js'
import { errorText, formatDate, toIso } from '../../shared/view.js'
import { applicationStates, materialLabels, activityMaterialCodes, admissionBlocked, terminalApplication, dualCertificationUsable, canDecideApplication, canSubmitSpecial } from '../../shared/admission.js'

const props = defineProps({ route: { type: Object, required: true } })
const role = computed(() => authState.context?.role)
const merchant = computed(() => role.value === 'FOOD_MERCHANT')
const organizer = computed(() => ['ORGANIZER_ADMIN', 'ORGANIZER_STAFF'].includes(role.value))
const marketRef = ref(props.route.marketRef || '')
const page = ref({ records: [], total: 0, pages: 0, pageNum: 1 })
const history = ref({ records: [], total: 0, pages: 0, pageNum: 1 })
const app = ref(null)
const current = ref(null)
const onboardingStatus = ref(null)
const onboardingLoaded = ref(false)
const merchantOnboardingReady = computed(() => !merchant.value || dualCertificationUsable(onboardingStatus.value))
const checked = ref(false)
const busy = ref(false)
const error = ref(null)
const notice = ref('')
const filter = ref('')
const extras = reactive({})
const form = reactive({
  projectsSummary: '',
  conditionsAccepted: false,
  consentGranted: false,
  allowMerchantName: true,
  allowBoothName: true,
  merchantDisplayName: '',
  scopeAcknowledged: false,
})
const consentWithdrawReason = ref('')
const review = reactive({ locationMatch: 'UNCLEAR', timeMatch: 'UNCLEAR', projectsMatch: 'UNCLEAR', affectedScope: '', reasonSummary: '', reliedMaterialCodes: [], reusableSpecialRef: '' })
const special = reactive({ conclusionCode: 'SUPPLEMENT_REQUIRED', basisSummary: '', dueAt: '' })
const decision = reactive({ conclusionCode: 'DENY', reasonSummary: '' })
const correction = reactive({ affectedScope: '', reasonSummary: '', dueAt: '' })
const reason = ref('')
const codes = computed(() => activityMaterialCodes(app.value))
const blocked = computed(() => admissionBlocked(app.value))
const canSubmit = computed(() => merchant.value && dualCertificationUsable(current.value) && !blocked.value)
const canReview = computed(() => organizer.value && checked.value && !blocked.value && app.value?.statusCode !== 'DRAFT' && (app.value?.statusCode !== 'DECIDED' || app.value?.reassessmentCode !== 'CLEAR'))
const canDecide = computed(() => canDecideApplication(app.value, role.value, checked.value))
const canSpecial = computed(() => canSubmitSpecial(app.value, role.value, checked.value))
const showSpecial = computed(() => app.value?.merchantTypeCode === 'FOOD_STALL' && app.value.specialRequired && app.value.reviewAccepted)
const latestCheck = computed(() => app.value?.certificationCheck)
const state = (value) => applicationStates[value] || value

function hydrate(value) {
  app.value = value
  checked.value = false
  form.projectsSummary = value.materials.find(m => m.materialCode === 'MAT-ACT-001')?.summary || ''
  form.conditionsAccepted = false
  form.consentGranted = Boolean(value.publicationConsent?.consentGranted)
  form.allowMerchantName = value.publicationConsent?.consentGranted ? Boolean(value.publicationConsent.allowMerchantName) : true
  form.allowBoothName = value.publicationConsent?.consentGranted ? Boolean(value.publicationConsent.allowBoothName) : true
  form.merchantDisplayName = value.publicationConsent?.authorizedMerchantDisplayName || ''
  form.scopeAcknowledged = Boolean(value.publicationConsent?.consentGranted)
  consentWithdrawReason.value = ''
  for (const key of Object.keys(extras)) delete extras[key]
  for (const code of activityMaterialCodes(value)) {
    const existing = value.materials.find(m => m.materialCode === code)
    extras[code] = { enabled: !!existing || value.currentActivityBasis.materialCodes.includes(code), summary: existing?.summary || '', files: [] }
  }
}
async function run(action) {
  busy.value = true; error.value = null; notice.value = ''
  try { await action() }
  catch (e) {
    error.value = e; checked.value = false
    // 暂停事实可能已在拒绝请求中提交；刷新事实但保留本地未提交表单。
    if (app.value && e.status !== 404 && e.status !== 403) {
      try { app.value = await getApplication(app.value.applicationRef) } catch { app.value = null }
    }
  } finally { busy.value = false }
}
async function loadList(pageNum = 1) {
  page.value = { records: [], total: 0, pages: 0, pageNum }
  if (!merchant.value && !marketRef.value) return
  page.value = await listApplications(merchant.value ? null : marketRef.value, { pageNum, pageSize: 10, statusCode: filter.value })
}
async function loadHistory(pageNum = 1) {
  history.value = await getApplicationHistory(app.value.applicationRef, { pageNum, pageSize: 10 })
}
async function loadDetail() {
  app.value = null; current.value = null; checked.value = false
  hydrate(await getApplication(props.route.applicationRef))
  if (merchant.value) current.value = await getMerchantCertifications(app.value.merchantRef)
  await loadHistory()
}
async function mutate(command, payload) {
  const value = await commandApplication(app.value.applicationRef, command, { ...payload, expectedVersion: app.value.version })
  hydrate(value)
  await loadHistory()
  notice.value = '操作已由服务端记录，当前事实已刷新。'
}
async function checkEligibility() {
  if (merchant.value) current.value = await getMerchantCertifications(app.value.merchantRef)
  const value = await commandApplication(app.value.applicationRef, 'eligibility-checks', { expectedVersion: app.value.version, reasonSummary: '办理前核对本活动当前双认证及主办组织资格' })
  app.value = value; checked.value = true
  await loadHistory()
  notice.value = '资格检查点已记录；恢复确认和人工重检仍须分别办理。'
}
async function submitMaterials() {
  current.value = await getMerchantCertifications(app.value.merchantRef)
  if (!dualCertificationUsable(current.value)) throw new Error('主体与经营资质认证须分别当前有效，请先处理认证。')
  const materials = []
  for (const code of codes.value) {
    const item = extras[code]
    if (!item.enabled) continue
    const fileRefs = []
    for (const file of item.files) fileRefs.push((await uploadActivityFile(file)).fileRef)
    materials.push({ materialCode: code, summary: item.summary, fileRefs })
  }
  const publicationConsent = form.consentGranted
    ? {
        consentGranted: true,
        allowMerchantName: form.allowMerchantName,
        allowBoothName: form.allowBoothName,
        merchantDisplayName: form.allowMerchantName ? form.merchantDisplayName : null,
        scopeAcknowledged: form.scopeAcknowledged,
      }
    : { consentGranted: false, allowMerchantName: false, allowBoothName: false, merchantDisplayName: null, scopeAcknowledged: false }
  await mutate(['DRAFT', 'CORRECTION_REQUIRED'].includes(app.value.statusCode) ? 'submissions' : 'material-updates', {
    projectsSummary: form.projectsSummary,
    conditionsAccepted: form.conditionsAccepted,
    policyVersion: app.value.currentActivityBasis.policyVersion,
    materials,
    publicationConsent,
  })
}
async function withdrawConsent() {
  if (!app.value || !consentWithdrawReason.value) return
  await merchantWithdrawApplicationConsent(app.value.applicationRef, { reasonSummary: consentWithdrawReason.value })
  await loadDetail()
  notice.value = '已单点撤回本场公开展示授权（若已处于公开状态则已立即下线）。'
}
async function decide() {
  await checkEligibility()
  if (!canDecide.value || (decision.conclusionCode === 'ALLOW' && app.value.specialRequired && !app.value.specialSatisfied)) throw new Error('资格或复核依据发生变化，须完成恢复确认、活动复核及适用专项确认。')
  await mutate('decisions', decision)
}
async function download(material, fileRef) {
  const blob = await downloadActivityFile(app.value.applicationRef, material.materialRef, fileRef)
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a'); link.href = url; link.download = fileRef; link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
async function loadMerchantOnboardingStatus() {
  if (!merchant.value) return
  try {
    let ownRef = authState.context?.merchantRef || ''
    if (!ownRef) {
      const list = await listMerchants({ pageNum: 1, pageSize: 1 })
      ownRef = list?.records?.[0]?.merchantRef || ''
    }
    onboardingStatus.value = ownRef ? await getMerchantCertifications(ownRef) : null
  } catch {
    onboardingStatus.value = null
  } finally {
    onboardingLoaded.value = true
  }
}
async function initializePage() {
  if (props.route.applicationRef) {
    await loadDetail()
    return
  }
  if (merchant.value) {
    await loadMerchantOnboardingStatus()
    if (!onboardingStatus.value?.merchantRef) {
      page.value = { records: [], total: 0, pages: 0, pageNum: 1 }
      return
    }
    try {
      await loadList()
    } catch (e) {
      if (merchantOnboardingReady.value) throw e
      page.value = { records: [], total: 0, pages: 0, pageNum: 1 }
    }
    return
  }
  await loadList()
}
onMounted(() => run(initializePage))
</script>

<template>
  <div class="page-heading"><div><span class="eyebrow">ACTIVITY ADMISSION</span><h1>{{ merchant ? '我的活动申请' : '活动准入办理' }}</h1><p>逐场独立申请、逐场人工复核；平台双认证与活动结论分别保留。</p></div><a class="button secondary" href="#/activity-applications">申请列表</a></div>
  <div v-if="error" role="alert" class="error-banner">{{ errorText(error) }}</div>
  <div v-if="notice" role="status" class="success-banner">{{ notice }}</div>
  <p v-if="busy" role="status">正在办理，请勿重复提交…</p>
  <p v-if="!merchant && !organizer" class="info-banner">平台管理员与平台认证审核员不能代作活动参加决定。</p>

  <template v-if="!route.applicationRef && (merchant || organizer)">
    <MerchantOnboardingGuide
      v-if="merchant && onboardingLoaded && !merchantOnboardingReady"
      :status="onboardingStatus"
      current-page="/activity-applications"
    />
    <section v-if="organizer || (onboardingLoaded && merchantOnboardingReady)" class="card"><form class="form-grid" @submit.prevent="run(async () => { if (merchant) { const draft = await createApplication(marketRef); navigate(`/activity-applications/${draft.applicationRef}`) } else await loadList() })">
      <div class="field wide"><label for="admission-market">市集引用</label><input id="admission-market" v-model.trim="marketRef" required pattern="mkt_[0-9a-f]{32}" placeholder="填写本次活动的市集引用" /><small>商户使用主办方提供的活动引用；草稿不代表已提交。</small></div>
      <div class="form-actions wide"><button class="button teal" :disabled="busy">{{ merchant ? '创建本场申请草稿' : '读取本场申请' }}</button></div>
    </form></section>
    <section v-if="organizer || page.records.length || merchantOnboardingReady" class="card"><h2>{{ merchant ? '本人申请记录' : '本场申请记录' }}</h2><form class="form-actions" @submit.prevent="run(() => loadList())"><label for="admission-filter">申请状态</label><select id="admission-filter" v-model="filter"><option value="">全部</option><option v-for="(label, code) in applicationStates" :key="code" :value="code">{{ label }}</option></select><button class="button secondary" :disabled="busy">查询</button></form>
      <p v-if="!page.records.length && !busy" class="empty-state">暂无可访问的申请。</p>
      <article v-for="item in page.records" :key="item.applicationRef" class="admission-list-item"><a :href="`#/activity-applications/${item.applicationRef}`">{{ item.applicationRef }}</a><p>{{ state(item.statusCode) }} · {{ item.marketRef }}</p></article>
      <PageControls :page="page" :loading="busy" @change="n => run(() => loadList(n))" />
    </section>
  </template>

  <template v-if="app">
    <section class="card"><div class="card-header"><div><h2>{{ state(app.statusCode) }}</h2><p class="code-value">{{ app.applicationRef }}</p></div><button class="button secondary" :disabled="busy" @click="run(loadDetail)">重新读取</button></div>
      <dl class="definition-list"><dt>本场市集</dt><dd>{{ app.marketRef }}</dd><dt>商户</dt><dd>{{ app.merchantRef }} · {{ app.merchantTypeCode === 'FOOD_STALL' ? '浙江食品摊贩' : '固定经营商户' }}</dd><dt>重审标记</dt><dd>{{ app.reassessmentCode }}</dd><dt>材料／复核版本</dt><dd>{{ app.materialVersion }} ／ {{ app.reviewRound }}</dd><dt>补正／专项期限</dt><dd>{{ formatDate(app.correctionDueAt) }}</dd></dl>
      <p v-if="blocked" class="info-banner">当前暂停办理。商户认证恢复后须本人确认继续，再由主办方重新检查；组织认证恢复不新增商户确认。</p>
      <p v-if="app.statusCode === 'DECIDED'" class="info-banner">历史决定保留。依据或认证变化须人工重审并追加接续决定。</p>
      <div class="form-actions"><button v-if="!terminalApplication(app) && app.statusCode !== 'DRAFT'" class="button secondary" :disabled="busy" @click="run(checkEligibility)">核对当前资格</button></div>
    </section>

    <section class="card"><h2>本场活动条件</h2><p>{{ app.currentActivityBasis.venueSummary }}</p><p>{{ formatDate(app.currentActivityBasis.plannedStartAt) }} 至 {{ formatDate(app.currentActivityBasis.plannedEndAt) }}</p><p>条件：{{ app.currentActivityBasis.conditionCodes.join('、') || '无额外条件' }}</p><p>必需材料：{{ app.currentActivityBasis.materialCodes.map(c => materialLabels[c] || c).join('、') }}</p></section>
    <section class="card"><h2>本场最小认证摘要快照</h2><p>每场正式提交独立生成，不复制其他活动快照，不提供平台认证原件。</p>
      <p v-if="!latestCheck">尚无正式提交快照。</p>
      <template v-else><p class="code-value">{{ latestCheck.checkRef }}</p><p>{{ latestCheck.checkpointCode }} · {{ formatDate(latestCheck.checkedAt) }}（历史检查点，不代表永久有效）</p>
        <div class="grid two"><div v-for="stage in ['subject','qualification']" :key="stage"><h3>{{ stage === 'subject' ? '主体认证' : '经营资质认证' }}</h3><dl class="definition-list"><dt>效力／版本</dt><dd>{{ latestCheck.summary[stage].currentEffectStatusCode }} ／ {{ latestCheck.summary[stage].certificationVersion }}</dd><dt>有效期限</dt><dd>{{ formatDate(latestCheck.summary[stage].effectiveAt) }} 至 {{ formatDate(latestCheck.summary[stage].expiresAt) }}</dd><template v-for="(value, key) in latestCheck.summary[stage].minimumStructuredSummary" :key="key"><dt>{{ key }}</dt><dd>{{ value }}</dd></template></dl></div></div>
      </template>
    </section>

    <section v-if="app.publicationConsent" class="card">
      <h2>本场活动期公开展示授权状态</h2>
      <p>
        当前状态：<strong>{{ app.publicationConsent.consentGranted ? '已授权活动期公开展示' : (app.publicationConsent.withdrawnAt ? '已主动撤回公开授权' : '未授权公开（不纳入批量公示）') }}</strong>
      </p>
      <p v-if="app.publicationConsent.consentGranted">
        已授权字段：{{ app.publicationConsent.allowMerchantName ? `商户名称（${app.publicationConsent.authorizedMerchantDisplayName}）` : '不公开商户名称' }}
        · {{ app.publicationConsent.allowBoothName ? '中签分配的摊位名称/编号' : '不公开摊位名称' }}
        · 授权于 {{ formatDate(app.publicationConsent.consentedAt) }}
      </p>
      <p v-if="app.publicationConsent.withdrawnAt" class="muted">
        撤回时间：{{ formatDate(app.publicationConsent.withdrawnAt) }} · 理由：{{ app.publicationConsent.withdrawReason }}
      </p>
      <p class="small-note">{{ app.publicationConsent.activePeriodScopeSummary }}</p>
      <p class="small-note">{{ app.publicationConsent.postEventScopeSummary }}</p>
      <form v-if="merchant && app.publicationConsent.consentGranted" class="form-grid" style="margin-top: 12px" @submit.prevent="run(withdrawConsent)">
        <div class="field wide">
          <label for="consent-withdraw-reason">申请不展示 / 单点撤回公开授权理由</label>
          <input id="consent-withdraw-reason" v-model.trim="consentWithdrawReason" required maxlength="1000" placeholder="填写撤回原因，提交后立刻退出公示或下线" />
        </div>
        <div class="form-actions wide">
          <button class="button danger" :disabled="busy || !consentWithdrawReason">随时单点撤回公开授权</button>
        </div>
      </form>
    </section>

    <section v-if="merchant && !terminalApplication(app)" class="card"><h2>{{ app.statusCode === 'DRAFT' ? '填写并正式提交' : '本场材料补正／更新' }}</h2><p v-if="current">主体认证：{{ current.subjectUsable ? '当前可用' : '当前不可用' }}；经营资质：{{ current.qualificationUsable ? '当前可用' : '当前不可用' }}。</p>
      <form class="form-grid" @submit.prevent="run(submitMaterials)"><div class="field wide"><label for="admission-projects">拟经营项目声明</label><textarea id="admission-projects" v-model.trim="form.projectsSummary" required maxlength="2000"></textarea></div>
        <div v-for="code in codes" :key="code" class="field wide"><label><input v-model="extras[code].enabled" type="checkbox" :disabled="app.currentActivityBasis.materialCodes.includes(code)" /> {{ materialLabels[code] }}</label><textarea v-if="extras[code].enabled" v-model.trim="extras[code].summary" :aria-label="materialLabels[code]" required maxlength="2000"></textarea><template v-if="extras[code].enabled && code !== 'MAT-ACT-006'"><label :for="`files-${code}`">本场新附件（可选，最多十份）</label><input :id="`files-${code}`" type="file" accept="image/png,image/jpeg,application/pdf" multiple @change="extras[code].files = Array.from($event.target.files).slice(0, 10)" /></template><small v-if="code === 'MAT-ACT-006'">仅最小摘要，不上传健康证明原件。</small></div>
        <div class="field wide consent-box">
          <h3>活动期公开展示授权（可选，默认不勾选）</h3>
          <p class="muted">不勾选不影响正常报名与审核；未勾选授权的商户在获准后不会被纳入主办方批量公开展示。</p>
          <label><input id="admission-pub-consent" v-model="form.consentGranted" type="checkbox" /> 同意中签并分配摊位后，在本次市集活动期公开页展示以下选定信息</label>
          <template v-if="form.consentGranted">
            <div class="info-banner" style="margin-top: 10px">
              <p><strong>展示用途：</strong>{{ app.publicationConsent?.purposeSummary }}</p>
              <p><strong>活动期引流展示（本次授权范围）：</strong>{{ app.publicationConsent?.activePeriodScopeSummary }}</p>
              <p><strong>活动后长期展示（单独说明，不含在本次授权内）：</strong>{{ app.publicationConsent?.postEventScopeSummary }}</p>
            </div>
            <div class="form-actions" style="margin-top: 10px">
              <label><input v-model="form.allowMerchantName" type="checkbox" /> 公开商户展示名称</label>
              <label><input v-model="form.allowBoothName" type="checkbox" /> 公开中签后分配的摊位名称/编号</label>
            </div>
            <div v-if="form.allowMerchantName" class="field" style="margin-top: 8px">
              <label for="admission-pub-merchant-name">拟对外公开的商户展示名称（若主办方后续改名须您重新确认）</label>
              <input id="admission-pub-merchant-name" v-model.trim="form.merchantDisplayName" required maxlength="200" placeholder="填写希望在市集公开页展示的店铺/摊主名称" />
            </div>
            <label style="display: block; margin-top: 8px"><input id="admission-pub-ack" v-model="form.scopeAcknowledged" type="checkbox" required /> 我已清楚阅读上述展示字段、用途、活动期引流与活动后自动下线分别说明，以及随时单点撤回权利</label>
          </template>
        </div>
        <p class="info-banner wide">更新生成新材料版本；旧材料及附件留在历史中。新版本附件须本人重新上传，不复用平台认证原件或其他活动文件。</p>
        <label class="wide"><input v-model="form.conditionsAccepted" type="checkbox" required /> 我已核对并接受上方本场活动条件与食品安全义务</label>
        <div class="form-actions wide"><button class="button teal" :disabled="busy || !canSubmit">{{ ['DRAFT','CORRECTION_REQUIRED'].includes(app.statusCode) ? '正式提交本场申请' : '提交本场材料更新' }}</button></div>
      </form>
      <form v-if="!app.decisions.length" class="form-grid" @submit.prevent="run(() => mutate('withdrawals', { reasonSummary: reason }))"><div class="field wide"><label for="admission-owner-reason">继续／撤回说明</label><textarea id="admission-owner-reason" v-model.trim="reason" required maxlength="1000"></textarea></div><div class="form-actions wide"><button v-if="app.statusCode === 'WAITING_MERCHANT_CONFIRMATION'" type="button" class="button teal" :disabled="busy || !reason" @click="run(() => mutate('continuation-confirmations', { reasonSummary: reason }))">认证恢复，本人确认继续申请</button><button class="button secondary" :disabled="busy">撤回本场申请</button></div></form>
    </section>

    <section v-if="organizer && !terminalApplication(app)" class="card"><h2>活动级人工复核</h2><p>仅本场唯一指定的当前活动审核责任人可办理。组织管理员身份不自动赋予最终决定权；提交时由服务端核验人员授权与当前指定。</p><p v-if="!checked" class="info-banner">请先点击“核对当前资格”，再办理复核或决定。</p>
      <form class="form-grid" @submit.prevent="run(() => mutate('reviews', { ...review, reusableSpecialRef: review.reusableSpecialRef || undefined }))">
        <div v-for="[key,label] in [['locationMatch','地点匹配'],['timeMatch','时段匹配'],['projectsMatch','经营项目匹配']]" :key="key" class="field"><label :for="`review-${key}`">{{ label }}</label><select :id="`review-${key}`" v-model="review[key]"><option value="UNCLEAR">不明确，须人工核对</option><option value="MISMATCH">不匹配</option><option value="MATCH">匹配</option></select></div>
        <div class="field wide"><label for="review-scope">本次核对／受影响范围</label><textarea id="review-scope" v-model.trim="review.affectedScope" required maxlength="1000"></textarea></div><div class="field wide"><label for="review-reason">复核依据与说明</label><textarea id="review-reason" v-model.trim="review.reasonSummary" required maxlength="1000"></textarea></div>
        <fieldset class="wide"><legend>本次引用的活动材料</legend><label v-for="m in app.materials" :key="m.materialRef" class="admission-choice"><input v-model="review.reliedMaterialCodes" type="checkbox" :value="m.materialCode" />{{ materialLabels[m.materialCode] }}</label></fieldset>
        <div v-if="app.specialConfirmations.some(s => s.conclusionCode === 'ALLOW_CONTINUE')" class="field wide"><label for="reuse-special">人工确认原专项仍适用（可选）</label><select id="reuse-special" v-model="review.reusableSpecialRef"><option value="">重新办理专项，不沿用</option><option v-for="s in app.specialConfirmations.filter(s => s.conclusionCode === 'ALLOW_CONTINUE')" :key="s.specialRef" :value="s.specialRef">{{ s.specialRef }} · {{ s.basisSummary }}</option></select><small>仅本申请、依据与引用材料未实质变化时允许；不会跨活动沿用。</small></div>
        <div class="form-actions wide"><button class="button teal" :disabled="busy || !canReview">提交活动复核</button></div>
      </form>
      <p v-if="app.merchantTypeCode === 'FOOD_STALL'" class="info-banner">地点、时段或经营项目不匹配／不明确，必须进入本活动专项确认，不会自动通过。</p><p v-else class="info-banner">固定经营商户差异需 MAT-ACT-004，不能进入摊贩专项确认。</p>
      <details><summary>要求补正</summary><form class="form-grid" @submit.prevent="run(() => mutate('correction-requests', { ...correction, dueAt: toIso(correction.dueAt)?.replace(/Z$/, '') }))"><div class="field wide"><label for="correction-scope">补正范围</label><textarea id="correction-scope" v-model.trim="correction.affectedScope" required maxlength="1000"></textarea></div><div class="field wide"><label for="correction-reason">补正原因</label><textarea id="correction-reason" v-model.trim="correction.reasonSummary" required maxlength="1000"></textarea></div><div class="field"><label for="correction-due">补正期限（由责任人明确）</label><input id="correction-due" v-model="correction.dueAt" type="datetime-local" required /></div><button class="button secondary" :disabled="busy || !canReview || app.statusCode === 'DECIDED'">发出补正要求</button></form></details>
      <details><summary>依据实质变化，发起人工重审</summary><form @submit.prevent="run(() => mutate('reassessment-requests', { reasonSummary: reason }))"><label for="reassess-reason">受影响依据及原因</label><textarea id="reassess-reason" v-model.trim="reason" required maxlength="1000"></textarea><button class="button secondary" :disabled="busy || app.statusCode === 'DRAFT'">发起人工重审</button></form></details>
    </section>
    <section v-if="organizer && showSpecial" class="card"><h2>食品摊贩专项确认</h2><p>仅本活动有效，不回写平台认证。{{ app.specialSatisfied ? '已有允许继续结论' : '尚未取得允许继续结论' }}</p><form class="form-grid" @submit.prevent="run(() => mutate('special-confirmations', { ...special, dueAt: special.dueAt ? toIso(special.dueAt).replace(/Z$/, '') : null }))"><div class="field"><label for="special-conclusion">专项结论</label><select id="special-conclusion" v-model="special.conclusionCode"><option value="SUPPLEMENT_REQUIRED">要求补充</option><option value="ALLOW_CONTINUE">允许本活动继续</option><option value="DENY_CONTINUE">不允许继续</option></select></div><div class="field wide"><label for="special-basis">专项依据摘要</label><textarea id="special-basis" v-model.trim="special.basisSummary" required maxlength="1000"></textarea></div><div v-if="special.conclusionCode === 'SUPPLEMENT_REQUIRED'" class="field"><label for="special-due">补充期限</label><input id="special-due" v-model="special.dueAt" type="datetime-local" required /></div><div class="form-actions wide"><button class="button teal" :disabled="busy || !canSpecial">记录专项结论</button></div></form></section>
    <section v-if="organizer && !terminalApplication(app)" class="card"><h2>参加决定</h2><p>须双认证当前有效、活动复核成立。允许参加还须适用的专项允许继续；每次提交重新检查，历史决定不覆盖。</p><form class="form-grid" @submit.prevent="run(decide)"><div class="field"><label for="decision-conclusion">参加结论</label><select id="decision-conclusion" v-model="decision.conclusionCode"><option value="DENY">不允许参加</option><option value="ALLOW">允许参加</option></select></div><div class="field wide"><label for="decision-reason">决定依据与理由</label><textarea id="decision-reason" v-model.trim="decision.reasonSummary" required maxlength="1000"></textarea></div><div class="form-actions wide"><button class="button teal" :disabled="busy || !canDecide || (decision.conclusionCode === 'ALLOW' && app.specialRequired && !app.specialSatisfied)">形成参加决定</button></div></form></section>

    <section class="card"><h2>本版活动材料</h2><p v-if="!app.materials.length">暂无正式提交材料。</p><article v-for="m in app.materials" :key="m.materialRef" class="admission-list-item"><h3>{{ materialLabels[m.materialCode] }}</h3><p class="admission-text">{{ m.summary }}</p><button v-for="f in m.fileRefs" :key="f" class="button secondary small" :disabled="busy" @click="run(() => download(m,f))">下载本场附件 {{ f }}</button></article></section>
    <section class="card"><h2>人工处理与接续记录</h2><article v-for="r in app.reviews" :key="r.reviewRef" class="admission-list-item"><h3>活动复核 · {{ r.conclusionCode }}</h3><p>{{ r.affectedScope }} · {{ r.reasonSummary }}</p><p>责任指定 {{ r.assignmentRef }} · {{ formatDate(r.createdAt) }}</p></article><article v-for="s in app.specialConfirmations" :key="s.specialRef" class="admission-list-item"><h3>专项确认 · {{ s.conclusionCode }}</h3><p>{{ s.basisSummary }}</p><p>{{ s.specialRef }} · {{ formatDate(s.createdAt) }}</p></article><article v-for="d in app.decisions" :key="d.decisionRef" class="admission-list-item"><h3>{{ d.conclusionCode === 'ALLOW' ? '允许参加' : '不允许参加' }} · {{ d.effectStatusCode }}</h3><p>{{ d.reasonSummary }}</p><p>责任指定 {{ d.assignmentRef }} · {{ formatDate(d.createdAt) }}</p><p>{{ d.decisionRef }}<template v-if="d.previousDecisionRef"> · 接续 {{ d.previousDecisionRef }}</template></p></article></section>
    <section class="card"><h2>申请历史</h2><article v-for="h in history.records" :key="h.historyRef" class="admission-list-item"><p>{{ state(h.fromStateCode) || '创建' }} → {{ state(h.toStateCode) }} · {{ h.reasonCode }}</p><p>{{ h.affectedScope }} · {{ formatDate(h.occurredAt) }}</p></article><PageControls :page="history" :loading="busy" @change="n => run(() => loadHistory(n))" /></section>
  </template>
</template>

<style scoped>
.admission-list-item { padding: 14px 0; border-bottom: 1px solid var(--line); overflow-wrap: anywhere; }
.admission-text { white-space: pre-wrap; }
.admission-choice { display: block; margin: 8px 0; }
.consent-box { border: 1px solid var(--line); border-radius: 10px; padding: 14px; background: var(--surface-alt, #fafafa); }
.small-note { font-size: 12px; color: var(--muted); }
dd { overflow-wrap: anywhere; }
details { margin-top: 20px; }
summary { cursor: pointer; margin-bottom: 12px; }
input[type=checkbox] { width: auto; }
</style>
