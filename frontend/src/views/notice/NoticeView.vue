<script setup>
import { onMounted, reactive, ref } from 'vue'
import { listNotifications } from '../../api/notice.js'
import { errorText, formatDate, neutralNotFound, targetText } from '../../shared/view.js'

const notifications = ref([])
const page = ref({ nextAfter: null })
const loading = ref(false)
const error = ref(null)
const filters = reactive({ unread: '' })

async function load(after = '') {
  loading.value = true
  error.value = null
  try {
    const result = await listNotifications({ after, size: 20, unread: filters.unread })
    notifications.value = result?.data || []
    page.value = result?.page || { nextAfter: null }
  } catch (caught) {
    error.value = caught
    notifications.value = []
  } finally {
    loading.value = false
  }
}

async function applyFilter() {
  await load()
}

onMounted(() => load())
</script>

<template>
  <div class="page-heading">
    <div><span class="eyebrow">MY NOTIFICATIONS</span><h1>我的通知</h1><p>通知列表由当前身份实时筛选；失权后服务端会重新校验可见范围。</p></div>
    <button class="button secondary" type="button" :disabled="loading" @click="load()">{{ loading ? '加载中…' : '刷新通知' }}</button>
  </div>

  <section class="card">
    <div class="toolbar">
      <div class="field" style="min-width: 220px"><label for="notification-unread">读取状态</label><select id="notification-unread" v-model="filters.unread"><option value="">全部通知</option><option value="true">仅未读</option><option value="false">仅已读</option></select></div>
      <button class="button secondary" type="button" :disabled="loading" @click="applyFilter">应用筛选</button>
    </div>
  </section>

  <div v-if="error" class="error-banner" role="alert">{{ neutralNotFound(error) ? '目标不可访问。' : errorText(error) }}</div>

  <section class="card">
    <div class="card-header"><div><h2>通知列表</h2><p>只展示冻结合同返回的标题、摘要、目标和时间。</p></div><span class="badge">{{ notifications.length }} 条</span></div>
    <div v-if="!loading && !notifications.length" class="empty-state">暂无可见通知。</div>
    <div v-else class="table-wrap">
      <table class="data-table">
        <thead><tr><th>通知</th><th>目标</th><th>可用时间</th><th>状态</th></tr></thead>
        <tbody>
          <tr v-for="notice in notifications" :key="notice.notificationRef">
            <td><strong>{{ notice.title }}</strong><small>{{ notice.typeCode }} · {{ notice.summary || '无摘要' }}</small></td>
            <td class="code-value">{{ targetText(notice.target) }}</td>
            <td>{{ formatDate(notice.availableAt) }}</td>
            <td><span class="badge" :class="{ warning: !notice.readAt }">{{ notice.readAt ? '已读' : '未读' }}</span><small>{{ notice.readAt ? formatDate(notice.readAt) : '等待查看' }}</small></td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-if="page.nextAfter" class="form-actions" style="margin-top: 18px"><button class="button secondary small" type="button" :disabled="loading" @click="load(page.nextAfter)">加载下一页</button></div>
  </section>
</template>
