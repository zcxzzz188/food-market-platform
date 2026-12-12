<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageControls from '../../components/PageControls.vue'
import { listMembers } from '../../api/organization.js'
import { assignReviewer } from '../../api/market.js'
import { navigate } from '../../router/index.js'
import { authState } from '../../stores/auth.js'
import { errorText, formatDate, localDateTime, neutralNotFound, toIso } from '../../shared/view.js'

const props = defineProps({ route: { type: Object, required: true } })
const marketRef = computed(() => props.route.marketRef || authState.context?.market?.ref || '')
const organizerRef = computed(() => authState.context?.organizer?.ref || '')
const memberOptions = ref([])
const memberPage = ref({ pageNum: 1, pages: 0, total: 0 })
const loadingMembers = ref(false)
const saving = ref(false)
const error = ref(null)
const success = ref('')
const latest = ref(null)
const form = reactive({ memberRef: '', assignedAt: localDateTime(), changeReason: '', expectedVersion: '' })

async function loadMemberOptions(pageNum = 1) {
  if (!organizerRef.value) return
  loadingMembers.value = true
  try {
    const result = await listMembers(organizerRef.value, { pageNum, pageSize: 100 })
    memberOptions.value = result.records
    memberPage.value = result
  } catch (caught) {
    error.value = caught
    memberOptions.value = []
  } finally {
    loadingMembers.value = false
  }
}

async function submit() {
  saving.value = true
  error.value = null
  success.value = ''
  const payload = {
    memberRef: form.memberRef,
    assignedAt: toIso(form.assignedAt),
    changeReason: form.changeReason,
  }
  if (form.expectedVersion !== '') payload.expectedVersion = Number(form.expectedVersion)
  try {
    const result = await assignReviewer(marketRef.value, payload)
    latest.value = result.data
    success.value = result.replayed ? '责任指定已按幂等事实回放。' : '当前活动责任已指定，关键待办和审计由服务端事务处理。'
  } catch (caught) {
    error.value = caught
  } finally {
    saving.value = false
  }
}

function openHistory() {
  if (!latest.value?.assignmentRef) return
  navigate(`/markets/${encodeURIComponent(marketRef.value)}/reviewer-assignments/${encodeURIComponent(latest.value.assignmentRef)}/history`)
}

onMounted(loadMemberOptions)
</script>

<template>
  <div class="page-heading">
    <div><span class="eyebrow">REVIEWER ASSIGNMENT</span><h1>活动责任指定</h1><p>指定人员必须是当前有效授权成员；最终责任唯一性和并发版本由后端裁决。</p></div>
    <span class="code-value">{{ marketRef || '未提供市集范围' }}</span>
  </div>

  <div v-if="error" class="error-banner" role="alert">{{ neutralNotFound(error) ? '目标不可访问。' : errorText(error) }}</div>
  <div v-if="success" class="success-banner" role="status">{{ success }}</div>
  <PageControls v-if="memberPage.pages > 1" :page="memberPage" :loading="loadingMembers" @change="loadMemberOptions" />

  <section class="card">
    <div class="card-header"><div><h2>指定当前责任人</h2><p>请求只发送冻结合同字段；不会发送 tenantId、客户端角色或任意状态字段。</p></div></div>
    <form class="form-grid" @submit.prevent="submit">
      <div class="field"><label for="reviewer-member">成员引用</label><input id="reviewer-member" v-model.trim="form.memberRef" list="reviewer-options" required minlength="34" maxlength="64" placeholder="mem_…" /><datalist id="reviewer-options"><option v-for="member in memberOptions" :key="member.memberRef" :value="member.memberRef">{{ member.accountRef }}</option></datalist></div>
      <div class="field"><label for="reviewer-assigned">指定时间</label><input id="reviewer-assigned" v-model="form.assignedAt" required type="datetime-local" /></div>
      <div class="field wide"><label for="reviewer-reason">变更原因</label><textarea id="reviewer-reason" v-model.trim="form.changeReason" required maxlength="500" placeholder="填写责任变更原因"></textarea></div>
      <div class="field"><label for="reviewer-version">期望版本（可选）</label><input id="reviewer-version" v-model="form.expectedVersion" min="0" type="number" /></div>
      <div class="form-actions wide"><button class="button teal" type="submit" :disabled="saving || !marketRef">{{ saving ? '提交中…' : '指定责任人' }}</button></div>
    </form>
  </section>

  <div v-if="latest" class="section-spacer"></div>
  <section v-if="latest" class="card">
    <div class="card-header"><div><h2>最近一次服务端结果</h2><p>通过资源限定路径查看该责任事件的审计历史。</p></div><button class="button secondary small" type="button" @click="openHistory">查看资源历史</button></div>
    <dl class="definition-list">
      <dt>责任引用</dt><dd class="code-value">{{ latest.assignmentRef }}</dd>
      <dt>成员引用</dt><dd class="code-value">{{ latest.memberRef }}</dd>
      <dt>当前状态</dt><dd><span class="badge" :class="{ danger: !latest.current }">{{ latest.current ? '当前' : '已结束' }}</span></dd>
      <dt>版本</dt><dd>{{ latest.version }}</dd>
      <dt>指定时间</dt><dd>{{ formatDate(latest.assignedAt) }}</dd>
    </dl>
  </section>

  <p v-if="loadingMembers" class="muted">正在加载组织成员候选…</p>
</template>
