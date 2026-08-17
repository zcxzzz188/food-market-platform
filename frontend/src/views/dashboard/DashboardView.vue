<script setup>
import { computed, onMounted, ref } from 'vue'
import { navigate } from '../../router/index.js'
import { loadContext, authState, roleLabel } from '../../stores/auth.js'
import { errorText } from '../../shared/view.js'

const loading = ref(false)
const error = ref(null)
const context = computed(() => authState.context || {})
const canManage = computed(() => ['PLATFORM_ADMIN', 'ORGANIZER_ADMIN'].includes(context.value.role))

async function reloadContext() {
  loading.value = true
  error.value = null
  try {
    await loadContext()
  } catch (caught) {
    error.value = caught
  } finally {
    loading.value = false
  }
}

onMounted(reloadContext)
</script>

<template>
  <div class="page-heading">
    <div>
      <span class="eyebrow">CURRENT CONTEXT</span>
      <h1>当前身份上下文</h1>
      <p>只展示服务端返回的最小有效范围，不接受客户端自报的租户、角色或责任声明。</p>
    </div>
    <button class="button secondary" type="button" :disabled="loading" @click="reloadContext">
      {{ loading ? '确认中…' : '重新确认' }}
    </button>
  </div>

  <div v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</div>

  <section class="grid three">
    <article class="card stat-card">
      <span class="eyebrow">ROLE</span>
      <span class="stat-value">{{ roleLabel(context.role) }}</span>
      <span class="stat-label">当前固定角色</span>
    </article>
    <article class="card stat-card">
      <span class="eyebrow">ORGANIZER</span>
      <span class="stat-value">{{ context.organizer?.ref || '平台范围' }}</span>
      <span class="stat-label">当前组织范围</span>
    </article>
    <article class="card stat-card">
      <span class="eyebrow">SCOPE</span>
      <span class="stat-value">{{ context.scopeConfirmed ? '已确认' : '待确认' }}</span>
      <span class="stat-label">服务端范围确认状态</span>
    </article>
  </section>

  <div class="section-spacer"></div>

  <section class="grid two">
    <article class="card">
      <div class="card-header">
        <div>
          <h2>会话范围</h2>
          <p>Access Token 只保存在当前页面内存，Refresh 由 HttpOnly Cookie 管理。</p>
        </div>
        <span class="badge">安全会话</span>
      </div>
      <dl class="definition-list">
        <dt>账户引用</dt><dd class="code-value">{{ context.accountRef || '—' }}</dd>
        <dt>角色代码</dt><dd>{{ context.role || '—' }}</dd>
        <dt>市集引用</dt><dd class="code-value">{{ context.market?.ref || '—' }}</dd>
        <dt>当前责任</dt><dd class="code-value">{{ context.currentReviewerAssignment?.ref || '—' }}</dd>
      </dl>
    </article>

    <article class="card">
      <div class="card-header">
        <div>
          <h2>下一步工作</h2>
          <p>页面权限只影响导航显示，最终授权仍由后端裁决。</p>
        </div>
      </div>
      <div class="stack-form">
        <button v-if="canManage && context.organizer?.ref" class="button secondary" type="button" @click="navigate(`/organizers/${context.organizer.ref}/members`)">
          查看组织成员
        </button>
        <button v-if="canManage && context.market?.ref" class="button secondary" type="button" @click="navigate(`/markets/${context.market.ref}/authorizations`)">
          管理活动授权
        </button>
        <button class="button secondary" type="button" @click="navigate('/notifications')">查看我的通知</button>
        <button class="button secondary" type="button" @click="navigate('/todos')">处理我的待办</button>
      </div>
    </article>
  </section>
</template>
