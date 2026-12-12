<script setup>
import { onMounted, ref } from 'vue'
import PageControls from '../../components/PageControls.vue'
import { getPublicMarket, listPublicMarkets } from '../../api/market.js'
import { listPublicParticipations } from '../../api/closeout.js'
import { errorText, formatDate } from '../../shared/view.js'

const props = defineProps({ route: { type: Object, required: true } })
const page = ref({ records: [], pageNum: 1, pages: 0, total: 0 })
const market = ref(null)
const loading = ref(false)
const error = ref(null)
const participants = ref({ records: [], total: 0, pageNum: 1, pages: 0 })
const participantError = ref(null), participantLoading = ref(false)
async function loadParticipants(pageNum = 1) {
  participantLoading.value = true; participantError.value = null
  participants.value = { records: [], total: 0, pageNum: 1, pages: 0 }
  try { participants.value = await listPublicParticipations(props.route.marketRef, { pageNum, pageSize: 10 }) }
  catch (e) { participantError.value = e }
  finally { participantLoading.value = false }
}
async function load(pageNum = 1) {
  loading.value = true
  error.value = null
  market.value = null
  page.value = { records: [], pageNum: 1, pages: 0, total: 0 }
  participants.value = { records: [], total: 0, pageNum: 1, pages: 0 }; participantError.value = null
  try {
    if (props.route.marketRef) { market.value = await getPublicMarket(props.route.marketRef); await loadParticipants() }
    else page.value = await listPublicMarkets({ pageNum })
  } catch (caught) { error.value = caught }
  finally { loading.value = false }
}
onMounted(() => load())
</script>

<template>
  <main class="main-content">
    <div class="page-heading"><div><h1>浙江食品市集</h1><p>已发布的市集信息与最小历史摘要 · 金华市金东区</p></div><div class="form-actions"><a href="#/public/markets" class="button secondary">市集列表</a><a href="#/login" class="button secondary">登录工作台</a><button class="button secondary" :disabled="loading" @click="load()">刷新</button></div></div>
    <p class="info-banner">事实结束后，市集仅保留最小历史摘要，商户与摊位默认下线；活动后继续公开必须重新确认。本页只展示允许公开的内容。</p>
    <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>
    <p v-if="loading" role="status">正在读取公开信息…</p>
    <div v-if="!loading && !error && !market && !page.records.length" class="empty-state">暂无已发布市集。</div>
    <article v-for="item in market ? [market] : page.records" :key="item.marketRef" class="card">
      <h2>{{ item.displayName }}</h2><p>{{ item.venueSummary || '当前无允许公开的地点信息' }}</p><p>计划时间：{{ formatDate(item.plannedStartAt) }} 至 {{ formatDate(item.plannedEndAt) }}</p><p>食品市集 · 金华市金东区</p><p v-if="item.demoDataFlag" class="info-banner">非官方演示数据，不代表官方验真。</p><a v-if="!market" :href="`#/public/markets/${item.marketRef}`" class="button secondary">查看市集</a>
    </article>
    <PageControls v-if="!route.marketRef" :page="page" :loading="loading" @change="load" />
    <section v-if="market" class="card"><h2>已确认公开的商户与摊位</h2><p v-if="participantError" class="error-banner" role="alert">{{ errorText(participantError) }}</p><p v-if="participantLoading" role="status">正在读取公开内容…</p><p v-else-if="!participants.records.length" class="empty-state">当前没有可公开的商户或摊位。未确认、已撤回及活动结束后未重新确认的对象不会展示。</p><article v-for="row in participants.records" :key="row.publicationRef" class="card"><h3 v-if="row.merchantDisplayName">{{ row.merchantDisplayName }}</h3><p v-if="row.boothDisplayName">{{ row.boothDisplayName }}</p><p>{{ row.periodCode === 'POST_EVENT' ? '活动后经重新确认继续公开' : '活动期经确认公开' }}</p><p v-if="row.demoDataFlag" class="info-banner">虚构演示数据，未经官方验真。</p></article><PageControls :page="participants" :loading="participantLoading" @change="loadParticipants" /></section>
  </main>
</template>
