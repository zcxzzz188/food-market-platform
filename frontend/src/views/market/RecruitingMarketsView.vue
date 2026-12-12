<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import MerchantOnboardingGuide from '../../components/MerchantOnboardingGuide.vue'
import PageControls from '../../components/PageControls.vue'
import { createApplication } from '../../api/admission.js'
import { listRecruitingMarkets } from '../../api/market.js'
import { getMerchantCertifications, listMerchants } from '../../api/merchant.js'
import { navigate } from '../../router/index.js'
import { dualCertificationUsable } from '../../shared/admission.js'
import { errorText, formatDate, toIso } from '../../shared/view.js'
import { authState } from '../../stores/auth.js'

const role = computed(() => authState.context?.role)
const isMerchant = computed(() => role.value === 'FOOD_MERCHANT')
const page = ref({ records: [], total: 0, pageNum: 1, pageSize: 10, pages: 0 })
const onboardingStatus = ref(null)
const onboardingLoaded = ref(false)
const merchantReady = computed(() => isMerchant.value && dualCertificationUsable(onboardingStatus.value))
const loading = ref(false)
const applyingRef = ref('')
const error = ref(null)

const filters = reactive({
  regionCode: '',
  startFrom: '',
  startTo: '',
  minRemainingSlots: '',
  allowedMerchantType: '',
})

const merchantTypeLabels = {
  FIXED_FOOD_MERCHANT: '固定经营食品商户',
  FOOD_STALL: '浙江食品摊贩',
}
const regionLabels = { JINHUA_JINDONG: '浙江省金华市金东区' }

function toUtcLocal(value) {
  if (!value) return ''
  const iso = toIso(value)
  return iso ? iso.replace(/Z$/, '') : ''
}

async function loadOnboarding() {
  if (!isMerchant.value) return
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

async function load(pageNum = 1) {
  if (!isMerchant.value) return
  loading.value = true
  error.value = null
  try {
    const query = {
      pageNum,
      pageSize: 10,
      regionCode: filters.regionCode || undefined,
      startFrom: toUtcLocal(filters.startFrom) || undefined,
      startTo: toUtcLocal(filters.startTo) || undefined,
      minRemainingSlots: filters.minRemainingSlots !== '' && filters.minRemainingSlots !== null ? Number(filters.minRemainingSlots) : undefined,
      allowedMerchantType: filters.allowedMerchantType || undefined,
    }
    page.value = await listRecruitingMarkets(query)
  } catch (caught) {
    error.value = caught
    page.value = { records: [], total: 0, pageNum: 1, pageSize: 10, pages: 0 }
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  Object.assign(filters, { regionCode: '', startFrom: '', startTo: '', minRemainingSlots: '', allowedMerchantType: '' })
  load(1)
}

async function applyMarket(item) {
  if (item.existingApplicationRef) {
    navigate(`/activity-applications/${item.existingApplicationRef}`)
    return
  }
  applyingRef.value = item.marketRef
  error.value = null
  try {
    const draft = await createApplication(item.marketRef)
    navigate(`/activity-applications/${draft.applicationRef}`)
  } catch (caught) {
    error.value = caught
  } finally {
    applyingRef.value = ''
  }
}

onMounted(async () => {
  await loadOnboarding()
  await load(1)
})
</script>

<template>
  <div class="page-heading">
    <div>
      <span class="eyebrow">RECRUITING MARKETS</span>
      <h1>正在招摊的市集</h1>
      <p>按地区、活动时间、剩余名额与允许商户类型筛选当前开放报名的市集；点“立即报名”一键进入申请。</p>
    </div>
    <button class="button secondary" :disabled="loading" @click="load(page.pageNum)">刷新列表</button>
  </div>

  <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>
  <p v-if="!isMerchant" class="info-banner">仅食品商户账号可浏览在招市集并提交报名。</p>

  <template v-if="isMerchant">
    <MerchantOnboardingGuide
      v-if="onboardingLoaded && !merchantReady"
      :status="onboardingStatus"
      current-page="/recruitment/markets"
      compact
    />

    <section class="card">
      <h2>筛选在招市集</h2>
      <p class="info-banner">
        名额口径说明：剩余名额 = 摊位参考总数 - 当前有效获准（ALLOW）商户数；名额、品类配额与剩余量仅供报名参考，提交报名不代表保证录用，仍须通过平台双认证校验及主办方人工复核决定。
      </p>
      <form class="form-grid" @submit.prevent="load(1)">
        <div class="field">
          <label for="rec-region">地区</label>
          <select id="rec-region" v-model="filters.regionCode">
            <option value="">全部地区</option>
            <option value="JINHUA_JINDONG">浙江省金华市金东区</option>
          </select>
        </div>
        <div class="field">
          <label for="rec-type">允许商户类型</label>
          <select id="rec-type" v-model="filters.allowedMerchantType">
            <option value="">全部类型</option>
            <option value="FIXED_FOOD_MERCHANT">固定经营食品商户</option>
            <option value="FOOD_STALL">浙江食品摊贩</option>
          </select>
        </div>
        <div class="field">
          <label for="rec-slots">最少剩余名额</label>
          <input id="rec-slots" v-model="filters.minRemainingSlots" type="number" min="0" placeholder="如 1（仅看有余量）" />
        </div>
        <div class="field">
          <label for="rec-from">活动开始不早于</label>
          <input id="rec-from" v-model="filters.startFrom" type="datetime-local" />
        </div>
        <div class="field">
          <label for="rec-to">活动开始不晚于</label>
          <input id="rec-to" v-model="filters.startTo" type="datetime-local" />
        </div>
        <div class="form-actions wide">
          <button class="button teal" :disabled="loading">筛选</button>
          <button class="button secondary" type="button" :disabled="loading" @click="resetFilters">重置筛选</button>
        </div>
      </form>
    </section>

    <section class="card">
      <h2>开放报名列表（共 {{ page.total }} 场）</h2>
      <p v-if="!page.records.length && !loading" class="empty-state">当前条件下暂无正在招摊的公开市集（受邀制市集请通过主办方分享的定向报名链接进入）。</p>
      <article v-for="item in page.records" :key="item.marketRef" class="market-recruit-card">
        <div class="card-header">
          <div>
            <h3>{{ item.displayName }}</h3>
            <p class="muted">主办方：{{ item.organizerDisplayName || item.organizerRef }} · {{ regionLabels[item.regionCode] || item.regionCode }} · {{ item.venueSummary || '地点见说明' }}</p>
          </div>
          <span class="badge">剩余名额：{{ item.remainingSlots ?? '未设上限' }} / 总数 {{ item.totalBoothSlots ?? '未设' }}</span>
        </div>

        <dl class="definition-list">
          <dt>活动时间</dt>
          <dd>{{ formatDate(item.plannedStartAt) }} 至 {{ formatDate(item.plannedEndAt) }}</dd>
          <dt>报名时间</dt>
          <dd>{{ item.applicationOpenAt || item.applicationDeadlineAt ? `${formatDate(item.applicationOpenAt)} 至 ${formatDate(item.applicationDeadlineAt)}` : '开放中（以主办方关闭窗口为准）' }}</dd>
          <dt>费用说明</dt>
          <dd>{{ item.feeSummary || '主办方暂未填写，以线下确认说明为准' }}</dd>
          <dt>可经营条件</dt>
          <dd>{{ item.operatingConditions || '符合食品安全与本场管理要求' }}</dd>
          <dt>允许类型</dt>
          <dd>{{ (item.allowedMerchantTypes || []).map(t => merchantTypeLabels[t] || t).join('、') || '固定经营食品商户、浙江食品摊贩' }}</dd>
          <dt>品类参考配额</dt>
          <dd v-if="item.categoryQuotas?.length">{{ item.categoryQuotas.map(q => `${q.categoryName} ${q.quotaCount} 席`).join('、') }}</dd>
          <dd v-else>未分品类配额</dd>
          <dt>预计何时有结果</dt>
          <dd>{{ item.resultExpectedSummary || '由主办方人工复核后通过站内通知公布' }}</dd>
        </dl>

        <div class="form-actions">
          <button
            class="button teal"
            type="button"
            :disabled="applyingRef === item.marketRef || (!merchantReady && !item.existingApplicationRef)"
            @click="applyMarket(item)"
          >
            {{ applyingRef === item.marketRef ? '正在进入…' : (item.existingApplicationRef ? '继续办理申请' : '立即报名') }}
          </button>
          <a v-if="item.inviteToken" class="button secondary" :href="`#/recruitment/invite/${item.inviteToken}`">查看招摊详情页</a>
          <span v-if="!merchantReady && !item.existingApplicationRef" class="muted">请先完成上方商户入驻双认证后再一键报名</span>
        </div>
      </article>
      <PageControls :page="page" :loading="loading" @change="load" />
    </section>
  </template>
</template>

<style scoped>
.market-recruit-card { border: 1px solid var(--line); border-radius: 12px; padding: 16px; margin-bottom: 16px; }
.market-recruit-card h3 { margin: 0 0 6px; }
</style>
