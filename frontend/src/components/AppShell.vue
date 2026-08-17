<script setup>
import { computed } from 'vue'
import { currentRoute, navigate } from '../router/index.js'
import { authState, logout, roleLabel } from '../stores/auth.js'

const context = computed(() => authState.context || {})
const organizerRef = computed(() => context.value.organizer?.ref)
const marketRef = computed(() => context.value.market?.ref)
const canManage = computed(() => ['PLATFORM_ADMIN', 'ORGANIZER_ADMIN'].includes(context.value.role))
const canReview = computed(() => ['PLATFORM_ADMIN', 'ORGANIZER_ADMIN'].includes(context.value.role))

function href(path) {
  return `#${path}`
}

function isActive(name) {
  return currentRoute.value.name === name
}

async function signOut() {
  try {
    await logout()
  } finally {
    navigate('/login')
  }
}
</script>

<template>
  <div class="shell">
    <aside class="sidebar">
      <a class="brand" :href="href('/')" @click="navigate('/')">
        <span class="brand-mark">食</span>
        <span class="brand-copy">
          浙江食品市集
          <small>平台工作台</small>
        </span>
      </a>

      <nav aria-label="主导航">
        <div class="nav-label">工作台</div>
        <div class="nav-group">
          <a class="nav-link" :class="{ active: isActive('dashboard') }" :href="href('/')" @click="navigate('/')">
            <span class="nav-icon">⌂</span>当前上下文
          </a>
          <a class="nav-link" :class="{ active: isActive('notifications') }" :href="href('/notifications')" @click="navigate('/notifications')">
            <span class="nav-icon">◌</span>我的通知
          </a>
          <a class="nav-link" :class="{ active: isActive('todos') }" :href="href('/todos')" @click="navigate('/todos')">
            <span class="nav-icon">✓</span>我的待办
          </a>
        </div>

        <template v-if="organizerRef && canManage">
          <div class="nav-label">组织与市集</div>
          <div class="nav-group">
            <a class="nav-link" :class="{ active: isActive('members') }" :href="href(`/organizers/${organizerRef}/members`)" @click="navigate(`/organizers/${organizerRef}/members`)">
              <span class="nav-icon">人</span>组织成员
            </a>
            <a v-if="marketRef" class="nav-link" :class="{ active: isActive('authorizations') }" :href="href(`/markets/${marketRef}/authorizations`)" @click="navigate(`/markets/${marketRef}/authorizations`)">
              <span class="nav-icon">权</span>活动授权
            </a>
            <a v-if="marketRef && canReview" class="nav-link" :class="{ active: isActive('reviewers') }" :href="href(`/markets/${marketRef}/reviewer-assignments`)" @click="navigate(`/markets/${marketRef}/reviewer-assignments`)">
              <span class="nav-icon">责</span>责任指定
            </a>
          </div>
        </template>
      </nav>

      <div class="sidebar-footer">
        <div class="user-chip">
          <strong>{{ roleLabel(context.role) }}</strong>
          <small>{{ context.accountRef || '会话未确认' }}</small>
        </div>
        <button class="button secondary small" type="button" @click="signOut">退出</button>
      </div>
    </aside>

    <div class="shell-content">
      <header class="topbar">
        <span class="topbar-kicker">SECURE OPERATIONS</span>
        <span class="topbar-context">{{ roleLabel(context.role) }} · {{ context.organizer?.ref || '平台范围' }}</span>
      </header>
      <main class="main-content">
        <slot />
      </main>
    </div>
  </div>
</template>
