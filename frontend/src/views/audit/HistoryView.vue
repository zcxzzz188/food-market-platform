<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { getAuthorizationHistory, getMemberHistory, getReviewerHistory } from '../../api/audit.js'
import { navigate } from '../../router/index.js'
import { errorText, formatDate, neutralNotFound, toIso } from '../../shared/view.js'

const props = defineProps({ route: { type: Object, required: true } })
const entries = ref([])
const page = ref({ nextAfter: null })
const loading = ref(false)
const error = ref(null)
const filters = reactive({ from: '', to: '', action: '' })

const title = computed(() => ({ member: '成员资源历史', authorization: '活动授权历史', reviewer: '责任指定历史' }[props.route.resourceType] || '资源历史'))
const scopeLabel = computed(() => props.route.organizerRef || props.route.marketRef || '—')

async function load(after = '') {
  loading.value = true
  error.value = null
  try {
    const query = { ...filters, from: toIso(filters.from), to: toIso(filters.to), after, size: 20 }
    let result
    if (props.route.resourceType === 'member') {
      result = await getMemberHistory(props.route.organizerRef, props.route.resourceRef, query)
    } else if (props.route.resourceType === 'authorization') {
      result = await getAuthorizationHistory(props.route.marketRef, props.route.resourceRef, query)
    } else {
      result = await getReviewerHistory(props.route.marketRef, props.route.resourceRef, query)
    }
    entries.value = result?.data || []
    page.value = result?.page || { nextAfter: null }
  } catch (caught) {
    error.value = caught
    entries.value = []
  } finally {
    loading.value = false
  }
}

function applyFilter() {
  load()
}

function back() {
  if (props.route.resourceType === 'member') navigate(`/organizers/${encodeURIComponent(props.route.organizerRef)}/members`)
  else if (props.route.resourceType === 'authorization') navigate(`/markets/${encodeURIComponent(props.route.marketRef)}/authorizations`)
  else navigate(`/markets/${encodeURIComponent(props.route.marketRef)}/reviewer-assignments`)
}

watch(() => props.route.resourceRef, () => load())
onMounted(() => load())
</script>

<template>
  <div class="page-heading">
    <div><span class="eyebrow">RESOURCE-LIMITED AUDIT</span><h1>{{ title }}</h1><p>历史查询沿用资源路径和当前授权，不提供全局审计入口或任意 targetType/tenantId 筛选。</p></div>
    <button class="button secondary" type="button" @click="back">返回资源</button>
  </div>

  <section class="card">
    <div class="card-header"><div><h2>资源范围</h2><p>范围：<span class="code-value">{{ scopeLabel }}</span> · 目标：<span class="code-value">{{ props.route.resourceRef }}</span></p></div><button class="button secondary small" type="button" :disabled="loading" @click="load()">{{ loading ? '加载中…' : '刷新历史' }}</button></div>
    <form class="form-grid" @submit.prevent="applyFilter">
      <div class="field"><label for="history-from">起始时间</label><input id="history-from" v-model="filters.from" type="datetime-local" /></div>
      <div class="field"><label for="history-to">结束时间</label><input id="history-to" v-model="filters.to" type="datetime-local" /></div>
      <div class="field"><label for="history-action">动作代码</label><input id="history-action" v-model.trim="filters.action" maxlength="64" pattern="[A-Z][A-Z0-9_]{0,63}" placeholder="例如 MEMBER_GRANTED" /></div>
      <div class="form-actions"><button class="button teal" type="submit" :disabled="loading">应用筛选</button></div>
    </form>
  </section>

  <div v-if="error" class="error-banner" role="alert">{{ neutralNotFound(error) ? '目标不可访问。' : errorText(error) }}</div>

  <section class="card">
    <div class="card-header"><div><h2>审计历史</h2><p>仅展示动作、结果、最小角色快照、原因和时间。</p></div><span class="badge">{{ entries.length }} 条</span></div>
    <div v-if="!loading && !entries.length" class="empty-state">暂无可见历史记录。</div>
    <div v-else class="table-wrap">
      <table class="data-table">
        <thead><tr><th>动作</th><th>结果</th><th>角色</th><th>原因</th><th>发生时间</th><th>审计引用</th></tr></thead>
        <tbody>
          <tr v-for="entry in entries" :key="entry.auditRef">
            <td><strong>{{ entry.actionCode }}</strong></td>
            <td><span class="badge" :class="{ danger: entry.resultCode !== 'SUCCESS' }">{{ entry.resultCode }}</span></td>
            <td>{{ entry.actorRole || '—' }}</td>
            <td>{{ entry.reasonCode || '—' }}</td>
            <td>{{ formatDate(entry.occurredAt) }}</td>
            <td class="code-value">{{ entry.auditRef }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-if="page.nextAfter" class="form-actions" style="margin-top: 18px"><button class="button secondary small" type="button" :disabled="loading" @click="load(page.nextAfter)">加载下一页</button></div>
  </section>
</template>
