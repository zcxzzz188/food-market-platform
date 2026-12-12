<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { authState } from '../stores/auth.js'
import { getMarket } from '../api/market.js'
import * as api from '../api/closeout.js'
import PageControls from './PageControls.vue'
import { closeoutLabels, canConfirmPublication, canPublish, canMerchantWithdrawPublication, parseSnapshot } from '../shared/closeout.js'
import { errorText, formatDate } from '../shared/view.js'

const props = defineProps({ site: { type: Object, required: true } })
const role = computed(() => authState.context?.role), admin = computed(() => role.value === 'ORGANIZER_ADMIN')
const item = ref(null), market = ref(null), busy = ref(false), error = ref(null), notice = ref(''), allowed = ref(false)
const history = ref({ records: [], total: 0, pageNum: 1, pages: 0 })
const form = reactive({ merchantDisplayName: '', boothDisplayName: '', basisSummary: '' }), reason = ref('')
const label = code => closeoutLabels[code] || code
async function loadHistory(pageNum = 1) { history.value = await api.getPublicationHistory(item.value.publicationRef, { pageNum, pageSize: 10 }) }
async function load() {
  allowed.value = false; item.value = null; history.value = { records: [], total: 0, pageNum: 1, pages: 0 }
  if (admin.value) market.value = await getMarket(props.site.marketRef)
  try { item.value = await api.getParticipationPublication(props.site.onsiteRef) } catch (e) { if (e.status !== 404) throw e }
  allowed.value = true
  if (item.value) await loadHistory()
}
async function run(action) {
  busy.value = true; error.value = null; notice.value = ''
  try { await action() } catch (e) {
    error.value = e
    if ([403, 404].includes(e.status)) { item.value = null; allowed.value = false; history.value.records = [] }
    else { try { await load() } catch { item.value = null; allowed.value = false; history.value.records = [] } }
  } finally { busy.value = false }
}
async function propose() {
  item.value = await api.proposePublication(props.site.onsiteRef, { expectedVersion: item.value?.version ?? 0,
    merchantDisplayName: form.merchantDisplayName || null, boothDisplayName: form.boothDisplayName || null, basisSummary: form.basisSummary })
  await loadHistory(); notice.value = '本阶段公开提案已保存，旧商户确认不再沿用。尚未发布。'
}
async function confirm() {
  item.value = await api.confirmPublication(item.value.publicationRef, { expectedVersion: item.value.version, reasonSummary: reason.value })
  await loadHistory(); notice.value = '商户本人确认已保存，仍须主办方管理员决定公开。'
}
async function decide(actionCode) {
  item.value = await api.decidePublication(item.value.publicationRef, { expectedVersion: item.value.version, actionCode, reasonSummary: reason.value })
  await loadHistory(); notice.value = actionCode === 'PUBLISH' ? '本对象公开已由管理员确认。' : '本对象公开已显式撤回。'
}
async function merchantWithdraw() {
  item.value = await api.merchantWithdrawPublication(item.value.publicationRef, { expectedVersion: item.value.version, reasonSummary: reason.value })
  await loadHistory(); notice.value = '已按您的意愿单点撤回本摊位公开展示，游客公开页已立即下线，同时原报名公开授权已失效。'
}
watch(() => [props.site.onsiteRef, props.site.version], () => run(load), { immediate: true })
</script>

<template>
  <section class="card"><div class="page-heading"><h2>本对象公开确认</h2><button class="button secondary" :disabled="busy" @click="run(load)">刷新公开依据</button></div><p v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</p><p v-if="notice" class="info-banner" role="status">{{ notice }}</p><p class="info-banner">事实结束即使本场尚未归档，活动期商户/摊位公开也会下线。活动后须管理员重新提案并决定；涉及商户字段须本人按新版本重新确认。</p>
    <template v-if="allowed"><p v-if="!item">尚未提出公开内容，不会因分配摊位或签到而自动公开。</p><template v-else><h3>{{ label(item.periodCode) }} · {{ label(item.stateCode) }}</h3><p>拟公开商户：{{ item.merchantDisplayName || '不公开商户字段' }} · 拟公开摊位：{{ item.boothDisplayName || '不公开摊位字段' }}</p><p>本阶段依据：{{ item.basisSummary }} · 确认来源：{{ label(item.consentSourceCode || 'MANUAL_CONFIRMATION') }}</p><p>商户本人确认：{{ item.merchantDisplayName ? (item.merchantConfirmed ? '已确认' : '待确认') : '不涉及商户字段' }} · 版本 {{ item.version }}</p><p v-if="item.stateCode === 'ENDED_OFFLINE'" class="info-banner">旧活动期依据不能重新发布。管理员须提交活动后新提案，旧商户确认也不能复用。</p></template>
      <form v-if="admin" class="stack-form" @submit.prevent="run(propose)"><h3>由管理员提出本阶段公开内容</h3><p>只填写允许游客看到的最小展示名称；留空表示本次不公开该类字段。新提案会重新开始人工确认。</p><div class="form-grid"><div class="field"><label for="publication-merchant">商户公开展示名称（可不公开）</label><input id="publication-merchant" v-model.trim="form.merchantDisplayName" maxlength="200" /></div><div class="field"><label for="publication-booth">摊位公开展示名称（可不公开）</label><input id="publication-booth" v-model.trim="form.boothDisplayName" maxlength="200" /></div></div><div class="field"><label for="publication-basis">本阶段公开依据（内部确认，不向游客展示）</label><textarea id="publication-basis" v-model.trim="form.basisSummary" required maxlength="1000"></textarea></div><button class="button secondary" :disabled="busy || (!form.merchantDisplayName && !form.boothDisplayName) || market?.lifecycleStatus === 'CANCELED'">保存本阶段新提案</button></form>
      <form v-if="item && (admin || canConfirmPublication(item, role) || canMerchantWithdrawPublication(item, role))" class="stack-form" @submit.prevent="run(admin ? () => decide('PUBLISH') : canConfirmPublication(item, role) ? confirm : merchantWithdraw)"><div class="field"><label for="publication-reason">本人核对、单点撤回或管理员决定理由</label><textarea id="publication-reason" v-model.trim="reason" required maxlength="1000"></textarea></div><div class="form-actions"><button v-if="canConfirmPublication(item, role)" class="button teal" :disabled="busy">本人确认上述商户公开字段</button><button v-if="canMerchantWithdrawPublication(item, role)" type="button" class="button danger" :disabled="busy || !reason" @click="run(merchantWithdraw)">本人单点撤回公开 / 申请不展示（立即下线）</button><template v-if="admin"><button class="button teal" :disabled="busy || !canPublish(item, role, market)">管理员确认发布</button><button type="button" class="button danger" :disabled="busy || !reason" @click="run(() => decide('WITHDRAW'))">显式撤回本对象公开</button></template></div><p v-if="admin && market?.publicStatus !== 'PUBLISHED'" class="info-banner">本场市集尚未发布，不能发布商户/摊位。请先在市集页面核对公开状态。</p></form>
      <div class="form-actions"><a :href="`#/public/markets/${site.marketRef}`">查看游客公开结果</a><a v-if="admin" :href="`#/markets/${site.marketRef}/completion`">办理本场完成与归档</a></div>
      <section v-if="item"><h3>公开确认追加历史</h3><article v-for="entry in history.records" :key="entry.historyRef" class="card"><p>{{ label(entry.actionCode) }} · {{ formatDate(entry.recordedAt) }} · 版本 {{ entry.version }}</p><p>{{ entry.actorAccountRef }}</p><template v-if="parseSnapshot(entry.snapshotJson)"><p>{{ label(parseSnapshot(entry.snapshotJson).periodCode) }} · {{ label(parseSnapshot(entry.snapshotJson).stateCode) }}</p><p>商户：{{ parseSnapshot(entry.snapshotJson).merchantDisplayName || '不公开' }} · 摊位：{{ parseSnapshot(entry.snapshotJson).boothDisplayName || '不公开' }}</p></template></article><PageControls :page="history" :loading="busy" @change="n => run(() => loadHistory(n))" /></section>
    </template>
  </section>
</template>
<style scoped>form, section { margin-top: 18px; } p, a { overflow-wrap: anywhere; }</style>
