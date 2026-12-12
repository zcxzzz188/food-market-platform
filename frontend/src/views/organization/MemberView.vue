<script setup>
import PageControls from '../../components/PageControls.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { listMembers, grantMember, revokeMember } from '../../api/organization.js'
import { createOrganizerInvitation, listOrganizerInvitations } from '../../api/governance.js'
import { navigate } from '../../router/index.js'
import { authState } from '../../stores/auth.js'
import { errorText, formatDate, localDateTime, neutralNotFound, toIso } from '../../shared/view.js'

const props = defineProps({ route: { type: Object, required: true } })
const organizerRef = computed(() => props.route.organizerRef || authState.context?.organizer?.ref || '')
const members = ref([])
const page = ref({ pageNum: 1, pageSize: 20, total: 0, pages: 0 })
const loading = ref(false)
const saving = ref(false)
const error = ref(null)
const success = ref('')
const revokeTarget = ref(null)

const grantForm = reactive({ accountRef: '', effectiveAt: localDateTime(), expiresAt: '' })
const revokeForm = reactive({ expectedVersion: 0, reason: '' })
const inviteForm = reactive({ targetLoginIdentifier: '', expiresInSeconds: 86400 })
const invitations = ref([])
const inviteLoading = ref(false)
const inviteSaving = ref(false)
const latestInviteCode = ref('')

function resetMessages() {
  error.value = null
  success.value = ''
}

async function loadMembers(pageNum = 1) {
  if (!organizerRef.value) return
  loading.value = true
  resetMessages()
  try {
    const result = await listMembers(organizerRef.value, { pageNum, pageSize: 20 })
    members.value = result?.records || []
    page.value = result
  } catch (caught) {
    error.value = caught
    members.value = []
  } finally {
    loading.value = false
  }
}

async function submitGrant() {
  saving.value = true
  resetMessages()
  try {
    const result = await grantMember(organizerRef.value, {
      accountRef: grantForm.accountRef,
      effectiveAt: toIso(grantForm.effectiveAt),
      expiresAt: toIso(grantForm.expiresAt),
    })
    success.value = result.replayed ? '成员关系已按幂等事实回放。' : '成员关系已建立，关键待办与审计由服务端事务处理。'
    grantForm.accountRef = ''
    await loadMembers()
  } catch (caught) {
    error.value = caught
  } finally {
    saving.value = false
  }
}

function openRevoke(member) {
  revokeTarget.value = member
  revokeForm.expectedVersion = member.version
  revokeForm.reason = ''
  resetMessages()
}

async function submitRevoke() {
  if (!revokeTarget.value) return
  saving.value = true
  resetMessages()
  try {
    const result = await revokeMember(organizerRef.value, revokeTarget.value.memberRef, {
      expectedVersion: Number(revokeForm.expectedVersion),
      reason: revokeForm.reason,
    })
    success.value = result.replayed ? '撤回请求已按幂等事实回放。' : '成员关系已撤回，历史不会被删除。'
    revokeTarget.value = null
    await loadMembers()
  } catch (caught) {
    error.value = caught
  } finally {
    saving.value = false
  }
}

function historyPath(memberRef) {
  return `/organizers/${encodeURIComponent(organizerRef.value)}/members/${encodeURIComponent(memberRef)}/history`
}

async function loadInvitations() {
  if (!organizerRef.value) return
  inviteLoading.value = true
  try {
    const result = await listOrganizerInvitations(organizerRef.value, { pageNum: 1, pageSize: 20 })
    invitations.value = result?.records || []
  } catch (caught) {
    error.value = caught
  } finally {
    inviteLoading.value = false
  }
}

async function submitInvitation() {
  inviteSaving.value = true
  resetMessages()
  latestInviteCode.value = ''
  try {
    const result = await createOrganizerInvitation(organizerRef.value, {
      targetLoginIdentifier: inviteForm.targetLoginIdentifier,
      expiresInSeconds: Number(inviteForm.expiresInSeconds) || 86400,
    })
    latestInviteCode.value = result.data?.inviteCode || ''
    success.value = '成员邀请已签发，请将一次性邀请码交由被邀请人确认加入。'
    inviteForm.targetLoginIdentifier = ''
    await loadInvitations()
  } catch (caught) {
    error.value = caught
  } finally {
    inviteSaving.value = false
  }
}

watch(organizerRef, () => { loadMembers(); loadInvitations() })
onMounted(() => { loadMembers(); loadInvitations() })
</script>

<template>
  <div class="page-heading">
    <div>
      <span class="eyebrow">ORGANIZER MEMBERS</span>
      <h1>组织成员</h1>
      <p>组织范围由当前会话和后端 MySQL 事实确定；跨租户目标只显示中性不可访问结果。</p>
    </div>
    <div class="toolbar">
      <span class="code-value">{{ organizerRef || '未提供组织范围' }}</span>
      <button class="button secondary" type="button" :disabled="loading" @click="loadMembers()">{{ loading ? '加载中…' : '刷新列表' }}</button>
    </div>
  </div>

  <div v-if="error" class="error-banner" role="alert">
    {{ neutralNotFound(error) ? '目标不可访问。' : errorText(error) }}
  </div>
  <div v-if="success" class="success-banner" role="status">{{ success }}</div>

  <section class="card">
    <div class="card-header">
      <div>
        <h2>发起成员邀请（按登录标识发现）</h2>
        <p>无需手填 36 位账户引用，按目标登录标识生成有时效的一次性邀请码，并在此跟踪邀请状态。</p>
      </div>
      <button class="button secondary small" type="button" :disabled="inviteLoading" @click="loadInvitations">
        {{ inviteLoading ? '加载中…' : '刷新邀请状态' }}
      </button>
    </div>
    <form class="form-grid" @submit.prevent="submitInvitation">
      <div class="field">
        <label for="invite-login">被邀请人登录标识</label>
        <input id="invite-login" v-model.trim="inviteForm.targetLoginIdentifier" required maxlength="255" placeholder="例如 staff_demo" />
      </div>
      <div class="field">
        <label for="invite-ttl">有效期（秒）</label>
        <input id="invite-ttl" v-model.number="inviteForm.expiresInSeconds" type="number" min="1" max="604800" required />
      </div>
      <div class="form-actions wide">
        <button class="button teal" type="submit" :disabled="inviteSaving || !organizerRef">
          {{ inviteSaving ? '签发中…' : '签发成员邀请' }}
        </button>
      </div>
    </form>
    <div v-if="latestInviteCode" class="success-banner" style="margin-top: 12px" role="status">
      一次性邀请码（仅本次显示，请及时复制）：<strong class="code-value">{{ latestInviteCode }}</strong>
    </div>
    <div v-if="!inviteLoading && !invitations.length" class="empty-state" style="margin-top: 12px">暂无已发出的成员邀请。</div>
    <div v-else-if="invitations.length" class="table-wrap" style="margin-top: 12px">
      <table class="data-table">
        <thead><tr><th>邀请引用</th><th>目标登录标识</th><th>状态</th><th>过期时间</th><th>接受时间 / 成员引用</th></tr></thead>
        <tbody>
          <tr v-for="inv in invitations" :key="inv.invitationRef">
            <td class="code-value">{{ inv.invitationRef }}</td>
            <td><strong>{{ inv.targetLoginIdentifier }}</strong><small class="code-value">{{ inv.targetAccountRef }}</small></td>
            <td><span class="badge" :class="{ danger: inv.status === 'EXPIRED' }">{{ inv.status }}</span></td>
            <td>{{ formatDate(inv.expiresAt) }}</td>
            <td>{{ inv.acceptedAt ? formatDate(inv.acceptedAt) : '—' }}<small class="code-value">{{ inv.memberRef || '' }}</small></td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>

  <div class="section-spacer"></div>

  <section class="card">
    <div class="card-header">
      <div>
        <h2>建立成员关系</h2>
        <p>请求严格使用冻结 OpenAPI 的 accountRef、effectiveAt、expiresAt 字段。</p>
      </div>
    </div>
    <form class="form-grid" @submit.prevent="submitGrant">
      <div class="field">
        <label for="member-account">账户引用</label>
        <input id="member-account" v-model.trim="grantForm.accountRef" required minlength="34" maxlength="64" placeholder="acct_…" />
      </div>
      <div class="field">
        <label for="member-effective">生效时间</label>
        <input id="member-effective" v-model="grantForm.effectiveAt" required type="datetime-local" />
      </div>
      <div class="field">
        <label for="member-expires">失效时间（可选）</label>
        <input id="member-expires" v-model="grantForm.expiresAt" type="datetime-local" />
      </div>
      <div class="form-actions wide">
        <button class="button teal" type="submit" :disabled="saving || !organizerRef">{{ saving ? '提交中…' : '建立成员关系' }}</button>
      </div>
    </form>
  </section>

  <div class="section-spacer"></div>

  <section class="card">
    <div class="card-header">
      <div>
        <h2>当前成员列表</h2>
        <p>列表只返回当前组织可见成员；不存在的下一页不会被客户端自行推断。</p>
      </div>
      <span class="badge">{{ members.length }} 条</span>
    </div>
    <div v-if="!loading && !members.length" class="empty-state">暂无可见成员，或当前范围没有列表数据。</div>
    <div v-else class="table-wrap">
      <table class="data-table">
        <thead><tr><th>成员</th><th>账户</th><th>生效区间</th><th>状态 / 版本</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="member in members" :key="member.memberRef">
            <td><strong class="code-value">{{ member.memberRef }}</strong><small>组织：{{ member.organizerRef }}</small></td>
            <td class="code-value">{{ member.accountRef }}</td>
            <td><strong>{{ formatDate(member.effectiveAt) }}</strong><small>至 {{ formatDate(member.expiresAt) }}</small></td>
            <td><span class="badge" :class="{ danger: !member.current }">{{ member.current ? '当前' : '历史' }}</span><small>版本 {{ member.version }}</small></td>
            <td>
              <div class="inline-actions">
                <button class="button secondary small" type="button" @click="navigate(historyPath(member.memberRef))">查看历史</button>
                <button v-if="member.current" class="button danger small" type="button" @click="openRevoke(member)">撤回</button>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <PageControls :page="page" :loading="loading" @change="loadMembers" />
  </section>

  <section v-if="revokeTarget" class="card">
    <div class="card-header">
      <div>
        <h2>撤回成员关系</h2>
        <p class="code-value">{{ revokeTarget.memberRef }}</p>
      </div>
      <button class="button secondary small" type="button" @click="revokeTarget = null">取消</button>
    </div>
    <form class="form-grid" @submit.prevent="submitRevoke">
      <div class="field">
        <label for="revoke-version">期望版本</label>
        <input id="revoke-version" v-model.number="revokeForm.expectedVersion" min="0" required type="number" />
      </div>
      <div class="field wide">
        <label for="revoke-reason">原因</label>
        <textarea id="revoke-reason" v-model.trim="revokeForm.reason" required maxlength="500" placeholder="填写撤回原因"></textarea>
      </div>
      <div class="form-actions wide"><button class="button danger" type="submit" :disabled="saving">确认撤回</button></div>
    </form>
  </section>
</template>
