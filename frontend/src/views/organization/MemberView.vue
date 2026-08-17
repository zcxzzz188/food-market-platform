<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { listMembers, grantMember, revokeMember } from '../../api/organization.js'
import { navigate } from '../../router/index.js'
import { authState } from '../../stores/auth.js'
import { errorText, formatDate, localDateTime, neutralNotFound, toIso } from '../../shared/view.js'

const props = defineProps({ route: { type: Object, required: true } })
const organizerRef = computed(() => props.route.organizerRef || authState.context?.organizer?.ref || '')
const members = ref([])
const page = ref({ nextAfter: null, size: 20 })
const loading = ref(false)
const saving = ref(false)
const error = ref(null)
const success = ref('')
const revokeTarget = ref(null)

const grantForm = reactive({ accountRef: '', effectiveAt: localDateTime(), expiresAt: '' })
const revokeForm = reactive({ expectedVersion: 0, reason: '' })

function resetMessages() {
  error.value = null
  success.value = ''
}

async function loadMembers(after = '') {
  if (!organizerRef.value) return
  loading.value = true
  resetMessages()
  try {
    const result = await listMembers(organizerRef.value, { after, size: 20 })
    members.value = result?.data || []
    page.value = result?.page || { nextAfter: null, size: members.value.length }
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

watch(organizerRef, () => loadMembers())
onMounted(() => loadMembers())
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
    <div v-if="page.nextAfter" class="form-actions" style="margin-top: 18px">
      <button class="button secondary small" type="button" :disabled="loading" @click="loadMembers(page.nextAfter)">加载下一页</button>
    </div>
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
