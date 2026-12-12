<script setup>
import { computed, onMounted, ref } from 'vue'
import MerchantOnboardingGuide from '../../components/MerchantOnboardingGuide.vue'
import { createApplication } from '../../api/admission.js'
import { getInviteLanding } from '../../api/market.js'
import { getMerchantCertifications, listMerchants } from '../../api/merchant.js'
import { navigate } from '../../router/index.js'
import { dualCertificationUsable } from '../../shared/admission.js'
import { errorText, formatDate } from '../../shared/view.js'
import { authState } from '../../stores/auth.js'

const props = defineProps({ route: { type: Object, required: true } })
const landing = ref(null)
const onboardingStatus = ref(null)
const onboardingLoaded = ref(false)
const loading = ref(false)
const submitting = ref(false)
const error = ref(null)

const isLoggedIn = computed(() => Boolean(authState.accessToken))
const role = computed(() => authState.context?.role)
const isMerchant = computed(() => role.value === 'FOOD_MERCHANT')
const merchantReady = computed(() => isMerchant.value && dualCertificationUsable(onboardingStatus.value))
const canApplyNow = computed(() => {
  if (!landing.value || !merchantReady.value) return false
  if (landing.value.existingApplicationRef) return true
  return landing.value.lifecycleStatus === 'CREATED_NOT_OPEN' && landing.value.applicationStatus === 'OPEN'
})

const merchantTypeLabels = {
  FIXED_FOOD_MERCHANT: '固定经营食品商户（企业/个体）',
  FOOD_STALL: '浙江食品摊贩',
}
const regionLabels = { JINHUA_JINDONG: '浙江省金华市金东区' }
const applicationWindowLabels = { NOT_OPEN: '尚未开放报名', OPEN: '正在接受报名', STOPPED: '报名已停止' }

function typeListText(types) {
  if (!types || !types.length) return '固定经营食品商户、浙江食品摊贩'
  return types.map((t) => merchantTypeLabels[t] || t).join('；')
}

async function load() {
  loading.value = true
  error.value = null
  try {
    landing.value = await getInviteLanding(props.route.inviteToken, { auth: isLoggedIn.value })
    if (isMerchant.value) {
      let ownRef = authState.context?.merchantRef || ''
      if (!ownRef) {
        const list = await listMerchants({ pageNum: 1, pageSize: 1 })
        ownRef = list?.records?.[0]?.merchantRef || ''
      }
      onboardingStatus.value = ownRef ? await getMerchantCertifications(ownRef) : null
      onboardingLoaded.value = true
    }
  } catch (caught) {
    error.value = caught
    landing.value = null
  } finally {
    loading.value = false
  }
}

function goToLogin() {
  const redirect = encodeURIComponent(`/recruitment/invite/${props.route.inviteToken}`)
  navigate(`/login?redirect=${redirect}`)
}

async function applyNow() {
  if (!landing.value) return
  if (landing.value.existingApplicationRef) {
    navigate(`/activity-applications/${landing.value.existingApplicationRef}`)
    return
  }
  submitting.value = true
  error.value = null
  try {
    const draft = await createApplication(landing.value.marketRef)
    navigate(`/activity-applications/${draft.applicationRef}`)
  } catch (caught) {
    error.value = caught
  } finally {
    submitting.value = false
  }
}

onMounted(() => load())
</script>

<template>
  <main class="invite-page">
    <div class="page-heading">
      <div>
        <span class="eyebrow">MARKET RECRUITMENT INVITATION</span>
        <h1>{{ landing?.displayName || '定向招摊报名页' }}</h1>
        <p>清晰了解受邀主办方、报名地点与时间、经营条件与名额口径、预计结果时间。</p>
      </div>
      <div class="form-actions">
        <a v-if="!isLoggedIn" class="button teal" href="#/login" @click.prevent="goToLogin">商户登录报名</a>
        <a v-if="isMerchant" class="button secondary" href="#/recruitment/markets">查看全部在招市集</a>
        <a class="button secondary" href="#/public/markets">市集公开信息</a>
      </div>
    </div>

    <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>
    <p v-if="loading" role="status">正在读取定向报名信息…</p>

    <template v-if="landing">
      <section class="card invite-grid">
        <article class="invite-block">
          <span class="eyebrow">1. 我受谁邀请</span>
          <h2>{{ landing.organizerDisplayName || '认证主办方' }}</h2>
          <p class="muted">主办组织编号：{{ landing.organizerRef }}</p>
          <p>招募方式：<strong>{{ landing.recruitmentMode === 'INVITE_ONLY' ? '定向受邀 / 熟客制市集' : '公开招摊 + 定向邀请' }}</strong></p>
        </article>

        <article class="invite-block">
          <span class="eyebrow">2. 去哪报名与时间</span>
          <h2>{{ landing.displayName }}</h2>
          <p>地区：{{ regionLabels[landing.regionCode] || landing.regionCode }}</p>
          <p>地点：{{ landing.venueSummary || '详见主办方通知' }}</p>
          <p>活动时间：{{ formatDate(landing.plannedStartAt) }} 至 {{ formatDate(landing.plannedEndAt) }}</p>
          <p>报名窗口：<span class="badge">{{ applicationWindowLabels[landing.applicationStatus] || landing.applicationStatus }}</span></p>
          <p v-if="landing.applicationOpenAt || landing.applicationDeadlineAt">
            报名时间：{{ formatDate(landing.applicationOpenAt) }} 至 {{ formatDate(landing.applicationDeadlineAt) }}
          </p>
        </article>

        <article class="invite-block">
          <span class="eyebrow">3. 要什么（条件、费用与名额）</span>
          <p><strong>费用说明：</strong>{{ landing.feeSummary || '主办方暂未填写，以线下沟通确认为准' }}</p>
          <p><strong>可经营条件：</strong>{{ landing.operatingConditions || '须符合食品安全与本场管理要求' }}</p>
          <p><strong>允许商户类型：</strong>{{ typeListText(landing.allowedMerchantTypes) }}</p>
          <p v-if="landing.conditionCodes?.length"><strong>活动附加条件：</strong>{{ landing.conditionCodes.join('、') }}</p>
          <p v-if="landing.materialCategoryCodes?.length"><strong>活动附加材料：</strong>{{ landing.materialCategoryCodes.join('、') }}</p>
          <div class="slot-box">
            <p>
              <strong>摊位参考总数：</strong>{{ landing.totalBoothSlots ?? '未设置' }}
              · <strong>当前有效获准：</strong>{{ landing.approvedCount }}
              · <strong>当前剩余名额：</strong>{{ landing.remainingSlots ?? '未设上限' }}
            </p>
            <p v-if="landing.categoryQuotas?.length">
              <strong>品类参考配额：</strong>
              <span v-for="(q, idx) in landing.categoryQuotas" :key="q.categoryName">
                {{ q.categoryName }} {{ q.quotaCount }} 席<template v-if="idx < landing.categoryQuotas.length - 1">、</template>
              </span>
            </p>
            <p class="info-banner">{{ landing.slotMeaningNotice }}</p>
          </div>
        </article>

        <article class="invite-block">
          <span class="eyebrow">4. 何时有结果</span>
          <p class="result-note">{{ landing.resultExpectedSummary || '提交报名后由主办方指定审核责任人人工复核，结果通过站内通知与申请页公布。' }}</p>
          <p class="muted">提示：所有准入均须经平台主体与经营资质双认证校验及本场人工复核决定。</p>
        </article>
      </section>

      <section class="card">
        <h2>立即报名</h2>
        <template v-if="!isLoggedIn">
          <p>请先使用已认证的食品商户账号登录，系统会自动返回本受邀报名页并支持一键发起申请。</p>
          <button class="button teal" type="button" @click="goToLogin">登录商户账号并继续报名</button>
        </template>
        <template v-else-if="!isMerchant">
          <p class="info-banner">当前登录身份不是食品商户，仅可预览定向报名页；报名须由食品商户本人提交。</p>
        </template>
        <template v-else>
          <MerchantOnboardingGuide
            v-if="onboardingLoaded && !merchantReady"
            :status="onboardingStatus"
            :current-page="`/recruitment/invite/${props.route.inviteToken}`"
          />
          <template v-if="merchantReady">
            <p v-if="landing.existingApplicationRef" class="info-banner">
              您已在本场市集创建申请（{{ landing.existingApplicationRef }} · {{ landing.existingApplicationStatus }}），可继续完善提交或查看进度。
            </p>
            <p v-else-if="landing.applicationStatus !== 'OPEN' || landing.lifecycleStatus !== 'CREATED_NOT_OPEN'" class="info-banner">
              本场市集当前未处于开放报名窗口，暂不可新建申请。
            </p>
            <button class="button teal" type="button" :disabled="submitting || !canApplyNow" @click="applyNow">
              {{ submitting ? '正在进入报名…' : (landing.existingApplicationRef ? '继续办理本场申请' : '立即报名（一键进入申请）') }}
            </button>
          </template>
        </template>
      </section>
    </template>
  </main>
</template>

<style scoped>
.invite-page { max-width: 1080px; margin: 0 auto; padding: 24px 16px; }
.invite-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(280px, 1fr)); gap: 18px; }
.invite-block { border: 1px solid var(--line); border-radius: 12px; padding: 16px; background: var(--surface, #fff); }
.invite-block h2 { margin-top: 6px; margin-bottom: 10px; font-size: 18px; }
.slot-box { margin-top: 10px; padding-top: 10px; border-top: 1px dashed var(--line); }
.result-note { font-size: 15px; font-weight: 600; }
</style>
