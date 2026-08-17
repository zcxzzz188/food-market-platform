<script setup>
import { onMounted, reactive, ref } from 'vue'
import { acknowledgeTodo, listTodos } from '../../api/notice.js'
import { errorText, formatDate, neutralNotFound, targetText } from '../../shared/view.js'

const todos = ref([])
const page = ref({ nextAfter: null })
const loading = ref(false)
const savingRef = ref('')
const error = ref(null)
const success = ref('')
const filters = reactive({ state: '' })

async function load(after = '') {
  loading.value = true
  error.value = null
  try {
    const result = await listTodos({ after, size: 20, state: filters.state })
    todos.value = result?.data || []
    page.value = result?.page || { nextAfter: null }
  } catch (caught) {
    error.value = caught
    todos.value = []
  } finally {
    loading.value = false
  }
}

async function applyFilter() {
  await load()
}

async function acknowledge(todo) {
  savingRef.value = todo.todoRef
  error.value = null
  success.value = ''
  try {
    const updated = await acknowledgeTodo(todo.todoRef, todo.version)
    const index = todos.value.findIndex((item) => item.todoRef === todo.todoRef)
    if (index >= 0) todos.value[index] = updated
    success.value = '待办已确认，服务端按当前权限和期望版本完成处理。'
  } catch (caught) {
    error.value = caught
  } finally {
    savingRef.value = ''
  }
}

onMounted(() => load())
</script>

<template>
  <div class="page-heading">
    <div><span class="eyebrow">MY TODOS</span><h1>我的待办</h1><p>关键责任待办与业务事实由后端同事务提交；确认动作携带 expectedVersion。</p></div>
    <button class="button secondary" type="button" :disabled="loading" @click="load()">{{ loading ? '加载中…' : '刷新待办' }}</button>
  </div>

  <section class="card">
    <div class="toolbar">
      <div class="field" style="min-width: 220px"><label for="todo-state">待办状态</label><select id="todo-state" v-model="filters.state"><option value="">全部状态</option><option value="PENDING">PENDING</option><option value="COMPLETED">COMPLETED</option><option value="TRANSFERRED">TRANSFERRED</option></select></div>
      <button class="button secondary" type="button" :disabled="loading" @click="applyFilter">应用筛选</button>
    </div>
  </section>

  <div v-if="error" class="error-banner" role="alert">{{ neutralNotFound(error) ? '目标不可访问。' : errorText(error) }}</div>
  <div v-if="success" class="success-banner" role="status">{{ success }}</div>

  <section class="card">
    <div class="card-header"><div><h2>待办列表</h2><p>列表不接受客户端传入的租户或责任声明。</p></div><span class="badge">{{ todos.length }} 条</span></div>
    <div v-if="!loading && !todos.length" class="empty-state">暂无可见待办。</div>
    <div v-else class="table-wrap">
      <table class="data-table">
        <thead><tr><th>待办</th><th>目标</th><th>截止时间</th><th>状态 / 版本</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="todo in todos" :key="todo.todoRef">
            <td><strong>{{ todo.title }}</strong><small>{{ todo.typeCode }} · {{ todo.summary || '无摘要' }}</small></td>
            <td class="code-value">{{ targetText(todo.target) }}</td>
            <td>{{ formatDate(todo.dueAt) }}</td>
            <td><span class="badge" :class="{ warning: todo.state === 'PENDING', danger: todo.state === 'TRANSFERRED' }">{{ todo.state }}</span><small>版本 {{ todo.version }}</small></td>
            <td><button v-if="todo.state === 'PENDING'" class="button teal small" type="button" :disabled="savingRef === todo.todoRef" @click="acknowledge(todo)">{{ savingRef === todo.todoRef ? '处理中…' : '确认待办' }}</button><span v-else class="muted">无需处理</span></td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-if="page.nextAfter" class="form-actions" style="margin-top: 18px"><button class="button secondary small" type="button" :disabled="loading" @click="load(page.nextAfter)">加载下一页</button></div>
  </section>
</template>
