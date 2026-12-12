<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageControls from '../../components/PageControls.vue'
import { listMembers } from '../../api/organization.js'
import { grantAuthorization, revokeAuthorization } from '../../api/market.js'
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
const revokeForm = reactive({ authorizationRef: '', expectedVersion: 0, reason: '' })
const grantForm = reactive({ memberRef: '', authorizationScopeCode: 'APPLICATION_REVIEW_ASSIST', effectiveAt: localDateTime(), expiresAt: '' })

function resetMessages() {
  error.value = null
  success.value = ''
}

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

async function submitGrant() {
  saving.value = true
  resetMessages()
  try {
    const result = await grantAuthorization(marketRef.value, {
      memberRef: grantForm.memberRef,
      authorizationScopeCode: grantForm.authorizationScopeCode,
      effectiveAt: toIso(grantForm.effectiveAt),
      expiresAt: toIso(grantForm.expiresAt),
    })
    latest.value = { kind: 'authorization', ...result.data }
    success.value = result.replayed ? '活动授权已按幂等事实回放。' : '活动授权已建立，关键待办和审计由服务端事务处理。'
  } catch (caught) {
    error.value = caught
  } finally {
    saving.value = false
  }
}

async function submitRevoke() {
  saving.value = true
  resetMessages()
  try {
    const result = await revokeAuthorization(marketRef.value, revokeForm.authorizationRef, {
      expectedVersion: Number(revokeForm.expectedVersion),
      reason: revokeForm.reason,
    })
    latest.value = { kind: 'authorization', ...result.data }
    success.value = result.replayed ? '撤回请求已按幂等事实回放。' : '活动授权已撤回，历史不会被删除。'
  } catch (caught) {
    error.value = caught
  } finally {
    saving.value = false
  }
}

function openHistory() {
  if (!latest.value?.authorizationRef) return
  navigate(`/markets/${encodeURIComponent(marketRef.value)}/authorizations/${encodeURIComponent(latest.value.authorizationRef)}/history`)
}

onMounted(loadMemberOptions)
</script>

<template>
  <div class="page-heading">
    <div>
      <span class="eyebrow">MARKET AUTHORIZATION</span>
      <h1>活动授权</h1>
      <p>冻结合同只提供建立、撤回和资源限定历史；本页不会自行补造授权列表接口。</p>
    </div>
    <span class="code-value">{{ marketRef || '未提供市集范围' }}</span>
  </div>

  <div v-if="error" class="error-banner" role="alert">{{ neutralNotFound(error) ? '目标不可访问。' : errorText(error) }}</div>
  <div v-if="success" class="success-banner" role="status">{{ success }}</div>
  <PageControls v-if="memberPage.pages > 1" :page="memberPage" :loading="loadingMembers" @change="loadMemberOptions" />

  <section class="grid two">
    <article class="card">
      <div class="card-header"><div><h2>建立活动授权</h2><p>成员候选来自当前组织的真实列表，最终活动范围由后端重新校验。</p></div></div>
      <form class="stack-form" @submit.prevent="submitGrant">
        <div class="field"><label for="authorization-member">成员引用</label><input id="authorization-member" v-model.trim="grantForm.memberRef" list="member-options" required minlength="34" maxlength="64" placeholder="mem_…" /><datalist id="member-options"><option v-for="member in memberOptions" :key="member.memberRef" :value="member.memberRef">{{ member.accountRef }}</option></datalist></div>
        <div class="field"><label for="authorization-scope">授权范围</label><select id="authorization-scope" v-model="grantForm.authorizationScopeCode"><option value="APPLICATION_REVIEW_ASSIST">APPLICATION_REVIEW_ASSIST</option><option value="ONSITE_OPERATION_ASSIST">ONSITE_OPERATION_ASSIST</option></select></div>
        <div class="field"><label for="authorization-effective">生效时间</label><input id="authorization-effective" v-model="grantForm.effectiveAt" required type="datetime-local" /></div>
        <div class="field"><label for="authorization-expires">失效时间（可选）</label><input id="authorization-expires" v-model="grantForm.expiresAt" type="datetime-local" /></div>
        <button class="button teal" type="submit" :disabled="saving || !marketRef">{{ saving ? '提交中…' : '建立授权' }}</button>
      </form>
    </article>

    <article class="card">
      <div class="card-header"><div><h2>撤回活动授权</h2><p>撤回必须带上服务端返回的期望版本，避免覆盖并发更新。</p></div></div>
      <form class="stack-form" @submit.prevent="submitRevoke">
        <div class="field"><label for="revoke-authorization">授权引用</label><input id="revoke-authorization" v-model.trim="revokeForm.authorizationRef" required minlength="34" maxlength="64" placeholder="auth_…" /></div>
        <div class="field"><label for="authorization-version">期望版本</label><input id="authorization-version" v-model.number="revokeForm.expectedVersion" min="0" required type="number" /></div>
        <div class="field"><label for="authorization-reason">原因</label><textarea id="authorization-reason" v-model.trim="revokeForm.reason" required maxlength="500" placeholder="填写撤回原因"></textarea></div>
        <button class="button danger" type="submit" :disabled="saving || !marketRef">{{ saving ? '提交中…' : '撤回授权' }}</button>
      </form>
    </article>
  </section>

  <div v-if="latest" class="section-spacer"></div>
  <section v-if="latest" class="card">
    <div class="card-header"><div><h2>最近一次服务端结果</h2><p>结果来自本次真实 API 响应，不作为未提供的列表接口替代。</p></div><button class="button secondary small" type="button" @click="openHistory">查看资源历史</button></div>
    <dl class="definition-list">
      <dt>授权引用</dt><dd class="code-value">{{ latest.authorizationRef }}</dd>
      <dt>成员引用</dt><dd class="code-value">{{ latest.memberRef }}</dd>
      <dt>授权范围</dt><dd>{{ latest.scopeCode }}</dd>
      <dt>当前状态</dt><dd><span class="badge" :class="{ danger: !latest.current }">{{ latest.current ? '当前' : '已撤回' }}</span></dd>
      <dt>版本</dt><dd>{{ latest.version }}</dd>
      <dt>生效时间</dt><dd>{{ formatDate(latest.effectiveAt) }}</dd>
    </dl>
  </section>

  <p v-if="loadingMembers" class="muted">正在加载组织成员候选…</p>
</template>
