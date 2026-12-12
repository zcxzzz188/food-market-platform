<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageControls from '../../components/PageControls.vue'
import { commandMarket, createMarket, getMarket, getMarketHistory, listMarkets, regenerateMarketInviteLink } from '../../api/market.js'
import { getOrganizerCertification } from '../../api/organization.js'
import { navigate } from '../../router/index.js'
import { authState } from '../../stores/auth.js'
import { errorText, formatDate, toIso } from '../../shared/view.js'
import { lifecycleCommands } from '../../shared/market.js'

const props = defineProps({ route: { type: Object, required: true } })
const page = ref({ records: [], pageNum: 1, pages: 0, total: 0 })
const history = ref({ records: [], pageNum: 1, pages: 0, total: 0 })
const historyKind = ref('lifecycle')
const market = ref(null)
const certification = ref(null)
const loading = ref(false)
const saving = ref(false)
const error = ref(null)
const success = ref('')
const filters = reactive({ lifecycleStatus: '', applicationStatus: '' })
const form = reactive({
  displayName: '',
  venueSummary: '',
  plannedStartAt: '',
  plannedEndAt: '',
  conditions: '',
  materialCategories: '',
  feeSummary: '',
  operatingConditions: '',
  applicationOpenAt: '',
  applicationDeadlineAt: '',
  resultExpectedSummary: '',
  totalBoothSlots: '',
  allowedMerchantTypes: ['FIXED_FOOD_MERCHANT', 'FOOD_STALL'],
  recruitmentMode: 'PUBLIC_AND_INVITE',
  categoryQuotas: [],
})
const copyNotice = ref('')
const command = reactive({ name: '', label: '', reason: '', occurredAt: '' })
const commands = computed(() => market.value ? lifecycleCommands(market.value) : [])
const inviteShareUrl = computed(() => {
  const token = market.value?.recruitment?.inviteToken
  if (!token) return ''
  return `${window.location.origin}${window.location.pathname}#/recruitment/invite/${token}`
})

function addQuotaRow() {
  form.categoryQuotas.push({ categoryName: '', quotaCount: 1 })
}

function removeQuotaRow(index) {
  form.categoryQuotas.splice(index, 1)
}

async function copyInviteUrl() {
  if (!inviteShareUrl.value) return
  try {
    await navigator.clipboard.writeText(inviteShareUrl.value)
    copyNotice.value = '定向报名链接已复制，可直接转发受邀商户。'
  } catch {
    copyNotice.value = `请手动复制链接：${inviteShareUrl.value}`
  }
}

async function regenerateInvite() {
  if (!market.value) return
  saving.value = true
  error.value = null
  copyNotice.value = ''
  try {
    market.value = await regenerateMarketInviteLink(market.value.marketRef)
    copyNotice.value = '定向报名链接已生成/刷新。'
  } catch (caught) {
    error.value = caught
  } finally {
    saving.value = false
  }
}

async function load(pageNum = 1) {
  loading.value = true
  error.value = null
  market.value = null
  try {
    if (props.route.marketRef) {
      market.value = await getMarket(props.route.marketRef)
      await loadHistory()
    } else {
      certification.value = await getOrganizerCertification(authState.context.organizer.ref)
      page.value = await listMarkets({ ...filters, pageNum })
    }
  } catch (caught) { error.value = caught }
  finally { loading.value = false }
}

async function loadHistory(pageNum = 1) {
  try { history.value = await getMarketHistory(props.route.marketRef, historyKind.value, { pageNum }) }
  catch (caught) { error.value = caught; history.value = { records: [], pageNum: 1, pages: 0, total: 0 } }
}

async function create() {
  saving.value = true
  error.value = null
  try {
    const split = (value) => value.split(/[,，\n]/).map((item) => item.trim()).filter(Boolean)
    const quotas = form.categoryQuotas
      .filter((row) => row.categoryName && row.categoryName.trim())
      .map((row) => ({ categoryName: row.categoryName.trim(), quotaCount: Number(row.quotaCount) }))
    const result = await createMarket({
      displayName: form.displayName,
      venueSummary: form.venueSummary,
      categoryCode: 'FOOD_MARKET',
      regionCode: 'JINHUA_JINDONG',
      plannedStartAt: toIso(form.plannedStartAt),
      plannedEndAt: toIso(form.plannedEndAt),
      applicationPolicy: { conditionCodes: split(form.conditions), materialCategoryCodes: split(form.materialCategories) },
      feeSummary: form.feeSummary || null,
      operatingConditions: form.operatingConditions || null,
      applicationOpenAt: form.applicationOpenAt ? toIso(form.applicationOpenAt) : null,
      applicationDeadlineAt: form.applicationDeadlineAt ? toIso(form.applicationDeadlineAt) : null,
      resultExpectedSummary: form.resultExpectedSummary || null,
      totalBoothSlots: form.totalBoothSlots !== '' && form.totalBoothSlots !== null ? Number(form.totalBoothSlots) : null,
      categoryQuotas: quotas.length ? quotas : null,
      allowedMerchantTypes: form.allowedMerchantTypes.length ? form.allowedMerchantTypes : ['FIXED_FOOD_MERCHANT', 'FOOD_STALL'],
      recruitmentMode: form.recruitmentMode,
    })
    navigate(`/markets/${result.marketRef}`)
  } catch (caught) { error.value = caught }
  finally { saving.value = false }
}

function choose(name, label) {
  Object.assign(command, { name, label, reason: '', occurredAt: '' })
  success.value = ''
}

async function submitCommand() {
  saving.value = true
  error.value = null
  success.value = ''
  try {
    const publication = ['PUBLISH', 'WITHDRAW'].includes(command.name)
    const payload = { expectedVersion: market.value.marketVersion, reason: command.reason }
    if (publication) payload.action = command.name
    else payload.occurredAt = toIso(command.occurredAt)
    market.value = await commandMarket(market.value.marketRef, publication ? 'publication' : command.name, payload)
    command.name = ''
    success.value = '服务端已记录本次动作，三轴状态已刷新。'
    await loadHistory()
  } catch (caught) { error.value = caught }
  finally { saving.value = false }
}

onMounted(() => load())
</script>

<template>
  <div class="page-heading"><div><h1>{{ route.marketRef ? '市集生命周期' : '我的市集' }}</h1><p>现实生命周期、申请窗口和活动期公开分别展示；所有流转由服务端确认。</p></div><button class="button secondary" :disabled="loading || saving" @click="load()">刷新</button></div>
  <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div><div v-if="success" class="success-banner" role="status">{{ success }}</div>
  <template v-if="!route.marketRef">
    <section class="card"><h2>创建食品市集</h2><p v-if="certification?.currentEffectStatus !== 'APPROVED_VALID'" class="info-banner">主办组织认证当前有效后才能创建市集。<a :href="`#/organizers/${authState.context?.organizer?.ref}/certification`">查看组织认证</a></p><form class="form-grid" @submit.prevent="create"><div class="field"><label for="market-name">市集名称</label><input id="market-name" v-model.trim="form.displayName" required maxlength="200" /></div><div class="field"><label for="market-venue">地点摘要（金华市金东区）</label><input id="market-venue" v-model.trim="form.venueSummary" maxlength="500" /></div><div class="field"><label for="market-start">计划开始时间</label><input id="market-start" v-model="form.plannedStartAt" required type="datetime-local" /></div><div class="field"><label for="market-end">计划结束时间</label><input id="market-end" v-model="form.plannedEndAt" :min="form.plannedStartAt" required type="datetime-local" /></div><div class="field"><label for="market-app-open">计划报名开始时间（可选）</label><input id="market-app-open" v-model="form.applicationOpenAt" type="datetime-local" /></div><div class="field"><label for="market-app-deadline">报名截止时间（可选）</label><input id="market-app-deadline" v-model="form.applicationDeadlineAt" :min="form.applicationOpenAt" type="datetime-local" /></div><div class="field"><label for="market-slots">摊位参考总数（可选）</label><input id="market-slots" v-model="form.totalBoothSlots" type="number" min="1" max="10000" placeholder="例如 30" /></div><div class="field"><label for="market-recruit-mode">招募方式</label><select id="market-recruit-mode" v-model="form.recruitmentMode"><option value="PUBLIC_AND_INVITE">公开招摊大厅 + 定向邀请链接</option><option value="INVITE_ONLY">仅受邀定向报名链接（熟客/受邀制）</option></select></div><div class="field wide"><label for="market-fee">费用说明（纯文字告知，不涉线上支付）</label><textarea id="market-fee" v-model.trim="form.feeSummary" maxlength="1000" placeholder="如摊位费标准、押金与退还说明"></textarea></div><div class="field wide"><label for="market-op-cond">可经营条件说明</label><textarea id="market-op-cond" v-model.trim="form.operatingConditions" maxlength="2000" placeholder="如供电/明火要求、限制品类、进场须知"></textarea></div><div class="field wide"><label for="market-result-time">预计何时有结果</label><input id="market-result-time" v-model.trim="form.resultExpectedSummary" maxlength="500" placeholder="例如：报名提交后 2 个工作日内站内公布复核结果" /></div><div class="field wide"><label>允许报名的商户类型</label><div class="form-actions"><label><input v-model="form.allowedMerchantTypes" type="checkbox" value="FIXED_FOOD_MERCHANT" /> 固定经营食品商户</label><label><input v-model="form.allowedMerchantTypes" type="checkbox" value="FOOD_STALL" /> 浙江食品摊贩</label></div></div><div class="field wide"><div class="toolbar"><label>品类参考配额（轻量参考，总和不得超过摊位总数）</label><button type="button" class="button secondary small" @click="addQuotaRow">添加品类配额</button></div><div v-for="(q, idx) in form.categoryQuotas" :key="idx" class="form-actions" style="margin-top: 8px"><input v-model.trim="q.categoryName" maxlength="64" placeholder="品类名称（如 饮品甜点）" /><input v-model.number="q.quotaCount" type="number" min="1" max="10000" style="max-width: 120px" /><button type="button" class="button danger small" @click="removeQuotaRow(idx)">移除</button></div><small class="info-banner" style="display: block; margin-top: 8px">名额口径提示：摊位总数、品类配额与剩余名额仅供报名参考，提交报名不代表保证录用，仍须通过平台双认证校验及本场人工复核决定。</small></div><div class="field"><label for="market-conditions">附加申请条件代码（逗号分隔，可空）</label><input id="market-conditions" v-model.trim="form.conditions" /></div><div class="field"><label for="market-materials">附加申请材料代码（逗号分隔，可空）</label><input id="market-materials" v-model.trim="form.materialCategories" /></div><button class="button teal" :disabled="saving || loading || certification?.currentEffectStatus !== 'APPROVED_VALID'">创建市集</button></form></section>
    <section class="card"><form class="form-grid" @submit.prevent="load()"><div class="field"><label for="market-life-filter">现实生命周期</label><select id="market-life-filter" v-model="filters.lifecycleStatus"><option value="">全部</option><option v-for="status in ['CREATED_NOT_OPEN','WAITING_TO_START','STARTED','FACT_ENDED','CANCELED','TERMINATED']" :key="status">{{ status }}</option></select></div><div class="field"><label for="market-app-filter">申请窗口</label><select id="market-app-filter" v-model="filters.applicationStatus"><option value="">全部</option><option v-for="status in ['NOT_OPEN','OPEN','STOPPED']" :key="status">{{ status }}</option></select></div><button class="button secondary" :disabled="loading">筛选市集</button></form><div v-if="!page.records.length" class="empty-state">暂无可见市集。</div><div v-for="item in page.records" :key="item.marketRef" class="card"><h3>{{ item.displayName }}</h3><p>{{ item.lifecycleStatus }} · {{ item.applicationStatus }} · {{ item.publicStatus }}</p><button class="button secondary" @click="navigate(`/markets/${item.marketRef}`)">管理市集</button></div><PageControls :page="page" :loading="loading" @change="load" /></section>
  </template>
  <template v-if="market">
    <div class="form-actions"><a :href="`#/markets/${market.marketRef}/onsite`">办理现场履约与逐对象公开</a><a :href="`#/markets/${market.marketRef}/completion`">办理完成与归档</a></div>
    <a class="button teal" :href="`#/markets/${market.marketRef}/onsite`">本场现场履约与整改</a>
    <section class="card"><h2>{{ market.displayName }}</h2><p class="code-value">{{ market.marketRef }}</p><div class="grid three"><div><h3>现实生命周期</h3><span class="badge">{{ market.lifecycleStatus }}</span></div><div><h3>申请窗口</h3><span class="badge">{{ market.applicationStatus }}</span></div><div><h3>活动期公开</h3><span class="badge">{{ market.publicStatus }}</span></div></div><p class="muted">{{ market.venueSummary }} · {{ formatDate(market.plannedStartAt) }} 至 {{ formatDate(market.plannedEndAt) }} · 版本 {{ market.marketVersion }}</p><p v-if="market.demoDataFlag" class="info-banner">非官方演示数据</p><div class="form-actions"><button v-for="[name, label] in commands" :key="name" class="button secondary" :disabled="saving" @click="choose(name, label)">{{ label }}</button><button v-if="market.publicStatus !== 'PUBLISHED' && !['CANCELED','TERMINATED'].includes(market.lifecycleStatus)" class="button teal" :disabled="saving" @click="choose('PUBLISH', '发布活动期公开信息')">发布公开信息</button><button v-if="market.publicStatus === 'PUBLISHED'" class="button danger" :disabled="saving" @click="choose('WITHDRAW', '撤回公开信息')">撤回公开信息</button></div></section>
    <section class="card"><h2>招商招摊信息与定向报名链接</h2><template v-if="market.recruitment"><dl class="definition-list"><dt>招募方式</dt><dd>{{ market.recruitment.recruitmentMode === 'INVITE_ONLY' ? '仅受邀定向报名链接（受邀/熟客制）' : '公开招摊大厅 + 定向邀请链接' }}</dd><dt>报名时间</dt><dd>{{ market.recruitment.applicationOpenAt || market.recruitment.applicationDeadlineAt ? `${formatDate(market.recruitment.applicationOpenAt)} 至 ${formatDate(market.recruitment.applicationDeadlineAt)}` : '未设起止时间（以手动开停招为准）' }}</dd><dt>费用说明</dt><dd>{{ market.recruitment.feeSummary || '未填写' }}</dd><dt>可经营条件</dt><dd>{{ market.recruitment.operatingConditions || '未填写' }}</dd><dt>预计何时有结果</dt><dd>{{ market.recruitment.resultExpectedSummary || '未填写' }}</dd><dt>摊位名额</dt><dd>参考总数：{{ market.recruitment.totalBoothSlots ?? '未设' }} · 当前有效获准：{{ market.recruitment.approvedCount }} · 已分配摊位：{{ market.recruitment.allocatedCount }} · 剩余名额：{{ market.recruitment.remainingSlots ?? '未设上限' }}</dd><dt>品类参考配额</dt><dd>{{ market.recruitment.categoryQuotas?.length ? market.recruitment.categoryQuotas.map(q => `${q.categoryName} ${q.quotaCount} 席`).join('、') : '未设置' }}</dd><dt>允许商户类型</dt><dd>{{ (market.recruitment.allowedMerchantTypes || []).map(t => t === 'FOOD_STALL' ? '浙江食品摊贩' : '固定经营食品商户').join('、') }}</dd></dl><p class="info-banner">{{ market.recruitment.slotMeaningNotice }}</p><div class="form-actions" style="margin-top: 12px"><template v-if="market.recruitment.inviteToken"><code class="code-value">{{ inviteShareUrl }}</code><button class="button teal" type="button" @click="copyInviteUrl">复制定向报名链接</button><a class="button secondary" :href="`#/recruitment/invite/${market.recruitment.inviteToken}`">预览定向报名页</a></template><button class="button secondary" type="button" :disabled="saving" @click="regenerateInvite">{{ market.recruitment.inviteToken ? '刷新定向链接' : '生成定向报名链接' }}</button></div><p v-if="copyNotice" class="success-banner" role="status" style="margin-top: 10px">{{ copyNotice }}</p></template></section>
    <section class="card"><h2>活动授权与审核责任</h2><a class="button teal" :href="`#/markets/${market.marketRef}/applications`">本场活动申请与准入办理</a><p>开放申请前须指定当前活动审核责任人。</p><div class="form-actions"><a class="button secondary" :href="`#/markets/${market.marketRef}/authorizations`">活动授权</a><a class="button secondary" :href="`#/markets/${market.marketRef}/reviewer-assignments`">指定审核责任人</a><a class="button secondary" :href="`#/public/markets/${market.marketRef}`">查看公开页</a></div></section>
    <section v-if="command.name" class="card"><h2>{{ command.label }}</h2><form class="form-grid" @submit.prevent="submitCommand"><div class="field wide"><label for="market-reason">本次操作的事实与理由</label><textarea id="market-reason" v-model.trim="command.reason" required maxlength="2000"></textarea></div><div v-if="!['PUBLISH','WITHDRAW'].includes(command.name)" class="field"><label for="market-occurred">发生时间（可空）</label><input id="market-occurred" v-model="command.occurredAt" type="datetime-local" /></div><div class="form-actions wide"><button class="button teal" :disabled="saving || loading">确认{{ command.label }}</button><button class="button secondary" type="button" :disabled="saving" @click="command.name = ''">取消操作</button></div></form></section>
    <section class="card"><div class="toolbar"><h2>市集历史</h2><label for="market-history" class="sr-only">历史类型</label><select id="market-history" v-model="historyKind" @change="loadHistory()"><option value="lifecycle">生命周期与申请窗口</option><option value="publication">活动期公开</option></select></div><div v-for="item in history.records" :key="item.historyRef" class="card-header"><div><strong>{{ item.transitionCode || item.actionCode }}</strong><p v-if="historyKind === 'lifecycle'">{{ item.fromLifecycleStatus }} → {{ item.toLifecycleStatus }} · {{ item.fromApplicationStatus }} → {{ item.toApplicationStatus }}</p><p v-else>{{ item.fromPublicStatus }} → {{ item.toPublicStatus }}</p><p>{{ item.reasonText }} · {{ formatDate(item.occurredAt) }}</p><small class="code-value">审计：{{ item.auditRef }}</small></div></div><PageControls :page="history" :loading="loading || saving" @change="loadHistory" /></section>
  </template>
</template>
