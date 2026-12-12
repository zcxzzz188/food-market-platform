<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { navigate } from '../../router/index.js'
import { loadContext, authState, roleLabel } from '../../stores/auth.js'
import {
  acceptMyInvitation,
  changeMyPassword,
  createManagedAccount,
  createOrganizer,
  listMyInvitations,
} from '../../api/governance.js'
import { errorText, formatDate } from '../../shared/view.js'

const loading = ref(false)
const error = ref(null)
const context = computed(() => authState.context || {})
const canManage = computed(() => ['PLATFORM_ADMIN', 'ORGANIZER_ADMIN'].includes(context.value.role))
const isPlatformAdmin = computed(() => context.value.role === 'PLATFORM_ADMIN')
const canViewMyInvitations = computed(() =>
  ['ORGANIZER_STAFF', 'ORGANIZER_ADMIN'].includes(context.value.role) && !context.value.passwordChangeRequired
)

const passwordForm = reactive({ currentPassword: '', newPassword: '' })
const passwordSaving = ref(false)
const passwordError = ref(null)
const passwordSuccess = ref('')

const accountForm = reactive({ loginIdentifier: '', initialPassword: '', roleCode: 'ORGANIZER_STAFF', organizerRef: '' })
const accountSaving = ref(false)
const accountError = ref(null)
const createdAccount = ref(null)

const orgForm = reactive({ displayName: '', adminAccountRef: '' })
const orgSaving = ref(false)
const orgError = ref(null)
const createdOrganizer = ref(null)

const myInvitations = ref([])
const invitationsLoading = ref(false)
const invitationError = ref(null)
const invitationSuccess = ref('')
const acceptForm = reactive({ inviteCode: '', invitationRef: '' })
const accepting = ref(false)

async function loadInvitations() {
  if (!canViewMyInvitations.value) return
  invitationsLoading.value = true
  invitationError.value = null
  try {
    const res = await listMyInvitations({ pageNum: 1, pageSize: 20 })
    myInvitations.value = res?.records || []
  } catch (caught) {
    invitationError.value = caught
  } finally {
    invitationsLoading.value = false
  }
}

async function reloadContext() {
  loading.value = true
  error.value = null
  try {
    await loadContext()
    if (canViewMyInvitations.value) {
      await loadInvitations()
    }
  } catch (caught) {
    error.value = caught
  } finally {
    loading.value = false
  }
}

async function submitPasswordChange() {
  passwordSaving.value = true
  passwordError.value = null
  passwordSuccess.value = ''
  try {
    await changeMyPassword({
      currentPassword: passwordForm.currentPassword,
      newPassword: passwordForm.newPassword,
    })
    passwordForm.currentPassword = ''
    passwordForm.newPassword = ''
    passwordSuccess.value = '密码已修改且旧会话已失效，请使用新密码重新登录。'
    window.dispatchEvent(new Event('auth-expired'))
    navigate('/login')
  } catch (caught) {
    passwordError.value = caught
  } finally {
    passwordSaving.value = false
  }
}

async function submitCreateAccount() {
  accountSaving.value = true
  accountError.value = null
  createdAccount.value = null
  try {
    const payload = {
      loginIdentifier: accountForm.loginIdentifier,
      initialPassword: accountForm.initialPassword,
      roleCode: accountForm.roleCode,
      organizerRef: accountForm.organizerRef || null,
    }
    const result = await createManagedAccount(payload)
    createdAccount.value = result.data
    accountForm.initialPassword = ''
  } catch (caught) {
    accountError.value = caught
  } finally {
    accountSaving.value = false
  }
}

async function submitCreateOrganizer() {
  orgSaving.value = true
  orgError.value = null
  createdOrganizer.value = null
  try {
    const result = await createOrganizer({
      displayName: orgForm.displayName,
      adminAccountRef: orgForm.adminAccountRef,
    })
    createdOrganizer.value = result.data
    orgForm.displayName = ''
    orgForm.adminAccountRef = ''
  } catch (caught) {
    orgError.value = caught
  } finally {
    orgSaving.value = false
  }
}

async function submitAcceptInvitation() {
  accepting.value = true
  invitationError.value = null
  invitationSuccess.value = ''
  try {
    const result = await acceptMyInvitation({
      inviteCode: acceptForm.inviteCode,
      invitationRef: acceptForm.invitationRef || null,
    })
    invitationSuccess.value = `已接受组织“${result.data.organizerDisplayName}”的成员邀请。`
    acceptForm.inviteCode = ''
    acceptForm.invitationRef = ''
    await reloadContext()
  } catch (caught) {
    invitationError.value = caught
  } finally {
    accepting.value = false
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
  <div v-if="context.passwordChangeRequired" class="error-banner" role="alert">
    当前账号首次登录须先修改初始密码，完成改密并重新登录后才可访问其他业务功能。
  </div>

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

  <div class="section-spacer"></div>

  <section class="card">
    <div class="card-header">
      <div>
        <h2>修改我的密码</h2>
        <p>须校验当前密码且新密码至少 8 位、按 UTF-8 编码不超过 72 字节，并含大写字母、小写字母、数字、特殊字符中三类；改密后旧会话立即失效。</p>
      </div>
      <span v-if="context.passwordChangeRequired" class="badge danger">首次登录必改密</span>
    </div>
    <div v-if="passwordError" class="error-banner" role="alert">{{ errorText(passwordError) }}</div>
    <div v-if="passwordSuccess" class="success-banner" role="status">{{ passwordSuccess }}</div>
    <form class="form-grid" @submit.prevent="submitPasswordChange">
      <div class="field">
        <label for="current-password">当前密码</label>
        <input id="current-password" v-model="passwordForm.currentPassword" type="password" autocomplete="current-password" required maxlength="256" />
      </div>
      <div class="field">
        <label for="new-password">新密码</label>
        <input id="new-password" v-model="passwordForm.newPassword" type="password" autocomplete="new-password" required minlength="8" maxlength="72" />
      </div>
      <div class="form-actions wide">
        <button class="button teal" type="submit" :disabled="passwordSaving">{{ passwordSaving ? '提交中…' : '确认修改密码' }}</button>
      </div>
    </form>
  </section>

  <template v-if="canViewMyInvitations">
    <div class="section-spacer"></div>
    <section class="card">
      <div class="card-header">
        <div>
          <h2>我的组织邀请</h2>
          <p>查看发给本账号的组织成员邀请，并凭一次性邀请码加入所属主办组织。</p>
        </div>
        <button class="button secondary small" type="button" :disabled="invitationsLoading" @click="loadInvitations">
          {{ invitationsLoading ? '加载中…' : '刷新邀请' }}
        </button>
      </div>
      <div v-if="invitationError" class="error-banner" role="alert">{{ errorText(invitationError) }}</div>
      <div v-if="invitationSuccess" class="success-banner" role="status">{{ invitationSuccess }}</div>
      <div v-if="!myInvitations.length" class="empty-state">暂无发给当前账号的组织邀请。</div>
      <div v-else class="table-wrap">
        <table class="data-table">
          <thead><tr><th>邀请引用</th><th>主办组织</th><th>状态</th><th>过期时间</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="inv in myInvitations" :key="inv.invitationRef">
              <td class="code-value">{{ inv.invitationRef }}</td>
              <td><strong>{{ inv.organizerDisplayName }}</strong><small class="code-value">{{ inv.organizerRef }}</small></td>
              <td><span class="badge">{{ inv.status }}</span></td>
              <td>{{ formatDate(inv.expiresAt) }}</td>
              <td>
                <button v-if="inv.status === 'PENDING'" class="button secondary small" type="button" @click="acceptForm.invitationRef = inv.invitationRef">
                  选定此邀请
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <form class="form-grid" style="margin-top: 16px" @submit.prevent="submitAcceptInvitation">
        <div class="field">
          <label for="accept-invite-code">一次性邀请码</label>
          <input id="accept-invite-code" v-model.trim="acceptForm.inviteCode" required placeholder="invc_…" />
        </div>
        <div class="field">
          <label for="accept-invite-ref">邀请引用（可选）</label>
          <input id="accept-invite-ref" v-model.trim="acceptForm.invitationRef" placeholder="inv_…" />
        </div>
        <div class="form-actions wide">
          <button class="button teal" type="submit" :disabled="accepting">{{ accepting ? '提交中…' : '接受邀请并加入组织' }}</button>
        </div>
      </form>
    </section>
  </template>

  <template v-if="isPlatformAdmin">
    <div class="section-spacer"></div>
    <section class="grid two">
      <article class="card">
        <div class="card-header">
          <div>
            <h2>受控开户</h2>
            <p>仅平台管理员可用；须显式指定业务角色（禁止授予平台管理员），首次登录强制改密。</p>
          </div>
        </div>
        <div v-if="accountError" class="error-banner" role="alert">{{ errorText(accountError) }}</div>
        <div v-if="createdAccount" class="success-banner" role="status">
          账号已创建：{{ createdAccount.loginIdentifier }}（<span class="code-value">{{ createdAccount.accountRef }}</span>，角色 {{ createdAccount.roleCode }}）
        </div>
        <form class="stack-form" @submit.prevent="submitCreateAccount">
          <div class="field">
            <label for="acct-login">登录标识</label>
            <input id="acct-login" v-model.trim="accountForm.loginIdentifier" required minlength="3" maxlength="64" />
          </div>
          <div class="field">
            <label for="acct-pass">初始密码（8 位以上，UTF-8 不超过 72 字节）</label>
            <input id="acct-pass" v-model="accountForm.initialPassword" type="password" required minlength="8" maxlength="72" />
          </div>
          <div class="field">
            <label for="acct-role">业务角色</label>
            <select id="acct-role" v-model="accountForm.roleCode">
              <option value="ORGANIZER_STAFF">组织工作人员 (ORGANIZER_STAFF)</option>
              <option value="ORGANIZER_ADMIN">组织管理员 (ORGANIZER_ADMIN)</option>
              <option value="FOOD_MERCHANT">食品商户 (FOOD_MERCHANT)</option>
              <option value="PLATFORM_CERT_REVIEWER">平台认证审核员 (PLATFORM_CERT_REVIEWER)</option>
            </select>
          </div>
          <div class="field">
            <label for="acct-org">所属组织引用（仅组织角色可选）</label>
            <input id="acct-org" v-model.trim="accountForm.organizerRef" placeholder="org_…" />
          </div>
          <button class="button teal" type="submit" :disabled="accountSaving">{{ accountSaving ? '创建中…' : '创建账号' }}</button>
        </form>
      </article>

      <article class="card">
        <div class="card-header">
          <div>
            <h2>新建主办组织</h2>
            <p>仅平台管理员可用；创建时须指定尚未绑定组织的有效 ORGANIZER_ADMIN 账号。</p>
          </div>
        </div>
        <div v-if="orgError" class="error-banner" role="alert">{{ errorText(orgError) }}</div>
        <div v-if="createdOrganizer" class="success-banner" role="status">
          组织已创建：{{ createdOrganizer.displayName }}（<span class="code-value">{{ createdOrganizer.organizerRef }}</span>）
        </div>
        <form class="stack-form" @submit.prevent="submitCreateOrganizer">
          <div class="field">
            <label for="org-name">组织名称</label>
            <input id="org-name" v-model.trim="orgForm.displayName" required maxlength="200" />
          </div>
          <div class="field">
            <label for="org-admin">组织管理员账户引用</label>
            <input id="org-admin" v-model.trim="orgForm.adminAccountRef" required placeholder="acct_…" />
          </div>
          <button class="button teal" type="submit" :disabled="orgSaving">{{ orgSaving ? '创建中…' : '创建组织' }}</button>
        </form>
      </article>
    </section>
  </template>
</template>
