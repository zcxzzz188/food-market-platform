<script setup>
import { computed, onMounted, ref } from 'vue'
import PageControls from '../../components/PageControls.vue'
import { authState } from '../../stores/auth.js'
import { navigate } from '../../router/index.js'
import { getMarket } from '../../api/market.js'
import { getCompletion, commandCompletion, getEndChecks } from '../../api/closeout.js'
import { closeoutLabels, criticalCount, canCheckCompletion, canComplete, canArchive, parseSnapshot } from '../../shared/closeout.js'
import { errorText, formatDate } from '../../shared/view.js'

const props = defineProps({ route: { type: Object, required: true } })
const role = computed(() => authState.context?.role)
const marketRef = ref(props.route.marketRef || authState.context?.market?.ref || '')
const market = ref(null), completion = ref(null), reason = ref(''), busy = ref(false), error = ref(null), notice = ref('')
const emptyPage = () => ({ records: [], total: 0, pageNum: 1, pages: 0 })
const history = ref(emptyPage())
const label = code => closeoutLabels[code] || code
async function loadHistory(pageNum = 1) { history.value = await getEndChecks(marketRef.value, { pageNum, pageSize: 10 }) }
async function load() {
  if (role.value !== 'ORGANIZER_ADMIN') throw new Error('完成与归档由本场主办方管理员办理。')
  if (!marketRef.value) return
  market.value = await getMarket(marketRef.value)
  completion.value = await getCompletion(marketRef.value)
  await loadHistory()
}
async function run(action) {
  busy.value = true; error.value = null; notice.value = ''
  try { await action() } catch (e) {
    error.value = e
    if ([403, 404].includes(e.status)) { completion.value = null; market.value = null; history.value = emptyPage() }
    else if (completion.value) { try { await load() } catch { completion.value = null; market.value = null; history.value = emptyPage() } }
  } finally { busy.value = false }
}
async function command(action) {
  completion.value = await commandCompletion(marketRef.value, action, { expectedVersion: completion.value.version, reasonSummary: reason.value })
  await loadHistory(); notice.value = action === 'end-checks' ? '本次检查已保存，请按三项异常和实际事实形成人工结果。' : '人工结果已追加保存，原检查和现场异常继续保留。'
}
onMounted(() => run(load))
</script>

<template>
  <div class="page-heading"><div><h1>活动完成与归档</h1><p>事实结束、完成质量与公开范围分别记录，归档不会替代整改复查。</p></div><button class="button secondary" :disabled="busy" @click="run(load)">刷新检查记录</button></div>
  <p v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</p><p v-if="notice" class="info-banner" role="status">{{ notice }}</p>
  <section v-if="role === 'ORGANIZER_ADMIN'" class="card"><form class="form-grid" @submit.prevent="navigate(`/markets/${marketRef}/completion`)"><div class="field"><label for="closeout-market">本场市集引用</label><input id="closeout-market" v-model.trim="marketRef" required pattern="mkt_[0-9a-f]{32}" /></div><button class="button secondary" :disabled="busy">查看本场完成情况</button></form></section>
  <template v-if="market && completion">
    <section class="card"><h2>{{ market.displayName }}</h2><p>现实生命周期：{{ market.lifecycleStatus }} · 申请窗口：{{ market.applicationStatus }} · 活动期公开：{{ market.publicStatus }}</p><div class="form-actions"><a :href="`#/markets/${marketRef}`">查看市集事实与三轴</a><a :href="`#/markets/${marketRef}/onsite`">查看现场履约与逐对象公开</a><a :href="`#/public/markets/${marketRef}`">查看游客公开投影</a></div><p class="info-banner">事实结束后，商户和摊位的活动期公开立即下线，已发布市集仅保留最小历史摘要；不等待本页检查或归档。活动后继续公开须另行重新确认。</p></section>
    <section class="card"><h2>{{ label(completion.stateCode) }}</h2><p>完成记录版本 {{ completion.version }}</p><p v-if="['NORMAL_COMPLETED','MINIMAL_ARCHIVED'].includes(completion.stateCode)" class="info-banner">本结果已形成，不提供覆写或重开入口。最小归档不表示异常已解决，后续解决仍在原现场事项追加记录。</p>
      <template v-if="completion.latestCheck"><p>最近检查：{{ formatDate(completion.latestCheck.recordedAt) }}</p><dl><dt>未关闭整改</dt><dd>{{ completion.latestCheck.openRectifications }}</dd><dt>未发起整改的异常巡查</dt><dd>{{ completion.latestCheck.unhandledInspections }}</dd><dt>未核对或异常签到</dt><dd>{{ completion.latestCheck.pendingAttendance }}</dd></dl><p v-if="criticalCount(completion.latestCheck)" class="error-banner">存在口径 A 未解决关键异常，不能标记正常完成，只能由管理员选择最小归档。</p><p v-else class="info-banner">最近检查三项均为零。形成结果时，服务端仍会重查最新事实。</p></template>
      <p v-if="!canCheckCompletion(completion, market, role) && completion.stateCode === 'PROCESSING'" class="info-banner">事实结束后才可结束检查；取消或终止还须有非草稿申请事实，由服务端核对。</p>
      <form v-if="canCheckCompletion(completion, market, role)" class="stack-form" @submit.prevent="run(() => command('end-checks'))"><div class="field"><label for="closeout-reason">本次人工核对依据与原因</label><textarea id="closeout-reason" v-model.trim="reason" required maxlength="1000"></textarea></div><div class="form-actions"><button class="button secondary" :disabled="busy">保存本次结束检查</button><button type="button" class="button teal" :disabled="busy || !reason || !canComplete(completion, market, role)" @click="run(() => command('normal-completions'))">确认正常完成</button><button type="button" class="button danger" :disabled="busy || !reason || !canArchive(completion, market, role)" @click="run(() => command('minimal-archives'))">形成带未解决异常的最小归档</button></div></form>
    </section>
    <section class="card"><h2>结束检查与结果历史</h2><p v-if="!history.records.length" class="empty-state">尚无结束检查记录。</p><article v-for="entry in history.records" :key="entry.checkRef" class="card"><h3>{{ label(entry.resultCode) }} · {{ formatDate(entry.recordedAt) }}</h3><p>未关闭整改 {{ entry.openRectifications }} · 未转整改异常 {{ entry.unhandledInspections }} · 待核对签到 {{ entry.pendingAttendance }}</p><p>{{ entry.reasonSummary }}</p><p class="muted">责任人 {{ entry.actorAccountRef }} · 版本 {{ entry.version }}</p><template v-if="parseSnapshot(entry.certificationSnapshot)"><p>检查点组织认证：{{ parseSnapshot(entry.certificationSnapshot).organizerEffect }}</p><p>主体不可用记录 {{ parseSnapshot(entry.certificationSnapshot).subjectUnavailable }} · 经营资质不可用记录 {{ parseSnapshot(entry.certificationSnapshot).qualificationUnavailable }}</p></template></article><PageControls :page="history" :loading="busy" @change="n => run(() => loadHistory(n))" /></section>
  </template>
</template>
<style scoped>.card { margin-bottom: 18px; } dl { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; } dd { margin: 0; } p, a { overflow-wrap: anywhere; }</style>
