<script setup>
import { computed, onMounted } from 'vue'
import AppShell from './components/AppShell.vue'
import LoginView from './views/auth/LoginView.vue'
import DashboardView from './views/dashboard/DashboardView.vue'
import MemberView from './views/organization/MemberView.vue'
import AuthorizationView from './views/market/AuthorizationView.vue'
import ReviewerView from './views/market/ReviewerView.vue'
import NoticeView from './views/notice/NoticeView.vue'
import TodoView from './views/notice/TodoView.vue'
import HistoryView from './views/audit/HistoryView.vue'
import CertificationView from './views/organization/CertificationView.vue'
import MarketView from './views/market/MarketView.vue'
import PublicMarketView from './views/market/PublicMarketView.vue'
import InviteLandingView from './views/market/InviteLandingView.vue'
import RecruitingMarketsView from './views/market/RecruitingMarketsView.vue'
import MerchantView from './views/merchant/MerchantView.vue'
import AdmissionView from './views/admission/AdmissionView.vue'
import OnsiteView from './views/onsite/OnsiteView.vue'
import CloseoutView from './views/closeout/CloseoutView.vue'
import { currentRoute, routePath, navigate } from './router/index.js'
import { authState, restoreSession } from './stores/auth.js'

const protectedViews = {
  dashboard: DashboardView,
  members: MemberView,
  authorizations: AuthorizationView,
  reviewers: ReviewerView,
  notifications: NoticeView,
  todos: TodoView,
  history: HistoryView,
  'organizer-certification': CertificationView,
  markets: MarketView,
  'recruiting-markets': RecruitingMarketsView,
  'invite-landing': InviteLandingView,
  'merchant-certifications': MerchantView,
  'activity-applications': AdmissionView,
  'onsite': OnsiteView,
  closeout: CloseoutView,
}

const activeView = computed(() => protectedViews[currentRoute.value.name] || DashboardView)

onMounted(() => {
  restoreSession()
})

function openDashboard() {
  navigate('/')
}
</script>

<template>
  <div v-if="authState.initializing" class="loading-screen">
    <div class="loading-card">
      <span class="eyebrow">FOOD MARKET PLATFORM</span>
      <h1>正在恢复安全会话</h1>
      <p>正在通过服务端会话确认当前身份。</p>
    </div>
  </div>

  <PublicMarketView v-else-if="currentRoute.name === 'public-markets'" :key="routePath" :route="currentRoute" />

  <InviteLandingView v-else-if="currentRoute.name === 'invite-landing' && !authState.accessToken" :key="routePath" :route="currentRoute" />

  <LoginView v-else-if="currentRoute.name === 'login' || !authState.accessToken" :route="currentRoute" />

  <AppShell v-else>
    <template #default>
      <component :is="activeView" :key="`${authState.context?.accountRef}:${routePath}`" :route="currentRoute" />
    </template>
  </AppShell>

  <button v-if="authState.accessToken && currentRoute.name === 'login'" class="sr-only" type="button" @click="openDashboard">
    返回工作台
  </button>
</template>
