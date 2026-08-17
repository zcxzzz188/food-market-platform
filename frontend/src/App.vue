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

  <LoginView v-else-if="currentRoute.name === 'login' || !authState.accessToken" />

  <AppShell v-else>
    <template #default>
      <component :is="activeView" :route="currentRoute" />
    </template>
  </AppShell>

  <button v-if="authState.accessToken && currentRoute.name === 'login'" class="sr-only" type="button" @click="openDashboard">
    返回工作台
  </button>
</template>
