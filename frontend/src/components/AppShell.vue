<script setup>
import { computed, ref } from 'vue'
import { currentRoute, navigate } from '../router/index.js'
import { authState, logout, roleLabel } from '../stores/auth.js'
import { errorText } from '../shared/view.js'

const context = computed(() => authState.context || {})
const organizerRef = computed(() => context.value.organizer?.ref)
const marketRef = computed(() => context.value.market?.ref)
const canManage = computed(() => ['PLATFORM_ADMIN', 'ORGANIZER_ADMIN'].includes(context.value.role))
const canReview = computed(() => ['PLATFORM_ADMIN', 'ORGANIZER_ADMIN'].includes(context.value.role))
const signOutError = ref('')

function href(path) {
  return `#${path}`
}

function isActive(name) {
  return currentRoute.value.name === name
}

async function signOut() {
  signOutError.value = ''
  try {
    await logout()
    navigate('/login')
  } catch (error) {
    signOutError.value = errorText(error)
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
          <a class="nav-link" href="#/public/markets">市集公开信息</a>
          <a v-if="context.role === 'ORGANIZER_ADMIN'" class="nav-link" :class="{ active: isActive('closeout') }" href="#/market-closeout">活动完成与归档</a>
          <a v-if="['FOOD_MERCHANT','ORGANIZER_ADMIN','ORGANIZER_STAFF'].includes(context.role)" class="nav-link" :class="{ active: isActive('onsite') }" href="#/onsite-participations">{{ context.role === 'FOOD_MERCHANT' ? '我的现场履约与整改' : '现场履约办理' }}</a>
          <a v-if="context.role === 'FOOD_MERCHANT'" class="nav-link" :class="{ active: isActive('recruiting-markets') }" href="#/recruitment/markets">正在招摊的市集</a>
          <a v-if="['FOOD_MERCHANT','ORGANIZER_ADMIN','ORGANIZER_STAFF'].includes(context.role)" class="nav-link" :class="{ active: isActive('activity-applications') }" href="#/activity-applications">{{ context.role === 'FOOD_MERCHANT' ? '我的活动申请' : '活动准入办理' }}</a>
          <a v-if="context.role === 'PLATFORM_ADMIN'" class="nav-link" href="#/organizers">组织认证治理</a>
          <a v-if="organizerRef && context.role === 'ORGANIZER_ADMIN'" class="nav-link" :href="`#/organizers/${organizerRef}/certification`">组织主体认证</a>
          <a v-if="context.role === 'ORGANIZER_ADMIN'" class="nav-link" href="#/markets">我的市集</a>
          <a v-if="['FOOD_MERCHANT','PLATFORM_CERT_REVIEWER','PLATFORM_ADMIN'].includes(context.role)" class="nav-link" href="#/merchant-certifications">{{ context.role === 'FOOD_MERCHANT' ? '商户注册与认证' : context.role === 'PLATFORM_ADMIN' ? '商户注册确认' : '商户认证人工复核' }}</a>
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
      <div v-if="signOutError" class="banner error" role="alert">{{ signOutError }}</div>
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
