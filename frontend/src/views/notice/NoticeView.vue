<script setup>
import PageControls from '../../components/PageControls.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import {
  confirmNotification,
  getContactSettings,
  listNotificationFollowups,
  listNotifications,
  markNotificationRead,
  recordNotificationFollowup,
  retryNotificationEmail,
  updateContactSettings,
} from '../../api/notice.js'
import { authState } from '../../stores/auth.js'
import { navigate } from '../../router/index.js'
import { errorText, formatDate, neutralNotFound, targetText } from '../../shared/view.js'
import { formatCountdown } from '../../shared/onsite.js'
import {
  CHANNEL_LABELS,
  CHANNEL_STATUS_LABELS,
  FOLLOWUP_CHANNEL_LABELS,
  FOLLOWUP_STATUS_LABELS,
  REACH_STATE_LABELS,
  buildReachTimeline,
} from '../../shared/notice.js'

const role = computed(() => authState.context?.role)
const canManageFollowups = computed(() => role.value && role.value !== 'FOOD_MERCHANT')

const activeTab = ref('inbox') // inbox | followups
const notifications = ref([])
const page = ref({ pageNum: 1, pageSize: 20, total: 0, pages: 0 })
const followups = ref([])
const followupPage = ref({ pageNum: 1, pageSize: 20, total: 0, pages: 0 })
const contact = ref(null)
const contactForm = reactive({ contactEmail: '', emailNotificationEnabled: true })

const loading = ref(false)
const busyRef = ref('')
const savingContact = ref(false)
const error = ref(null)
const noticeMessage = ref('')
const filters = reactive({ unread: '', reachState: '', followupStatus: 'PENDING' })
const confirmNotes = reactive({})
const followupForms = reactive({})

function ensureFollowupForm(ref) {
  if (!followupForms[ref]) {
    followupForms[ref] = { channelCode: 'MANUAL_CONTACT', followupNote: '' }
  }
  return followupForms[ref]
}

async function loadContact() {
  try {
    const data = await getContactSettings()
    contact.value = data
    contactForm.contactEmail = data?.contactEmail || ''
    contactForm.emailNotificationEnabled = data?.emailNotificationEnabled !== false
  } catch {
    contact.value = null
  }
}

async function saveContact() {
  savingContact.value = true
  error.value = null
  noticeMessage.value = ''
  try {
    contact.value = await updateContactSettings({
      contactEmail: contactForm.contactEmail.trim() || null,
      emailNotificationEnabled: contactForm.emailNotificationEnabled,
    })
    noticeMessage.value = '触达邮箱与邮件通道偏好已保存。'
  } catch (caught) {
    error.value = caught
  } finally {
    savingContact.value = false
  }
}

async function loadInbox(pageNum = 1) {
  loading.value = true
  error.value = null
  try {
    const result = await listNotifications({
      pageNum,
      pageSize: 20,
      unread: filters.unread || undefined,
      reachState: filters.reachState || undefined,
    })
    notifications.value = result?.records || []
    page.value = result
  } catch (caught) {
    error.value = caught
    notifications.value = []
  } finally {
    loading.value = false
  }
}

async function loadFollowups(pageNum = 1) {
  if (!canManageFollowups.value) return
  loading.value = true
  error.value = null
  try {
    const result = await listNotificationFollowups({
      pageNum,
      pageSize: 20,
      followupStatus: filters.followupStatus || undefined,
    })
    followups.value = result?.records || []
    followupPage.value = result
    for (const item of followups.value) {
      ensureFollowupForm(item.notificationRef)
    }
  } catch (caught) {
    error.value = caught
    followups.value = []
  } finally {
    loading.value = false
  }
}

async function refreshAll() {
  await loadContact()
  await loadInbox(page.value?.pageNum || 1)
  if (canManageFollowups.value) {
    await loadFollowups(followupPage.value?.pageNum || 1)
  }
}

async function markRead(item) {
  if (!item?.notificationRef || item.readAt) return
  busyRef.value = item.notificationRef
  error.value = null
  noticeMessage.value = ''
  try {
    const updated = await markNotificationRead(item.notificationRef)
    noticeMessage.value = '通知已标为已读（如需知悉回执，可点击“我已知晓并确认”）。'
    if (filters.unread === 'true') {
      await loadInbox(page.value?.pageNum || 1)
    } else {
      notifications.value = notifications.value.map(entry =>
        entry.notificationRef === updated.notificationRef ? updated : entry)
    }
  } catch (caught) {
    error.value = caught
  } finally {
    busyRef.value = ''
  }
}

async function confirmItem(item) {
  if (!item?.notificationRef || item.confirmedAt) return
  busyRef.value = item.notificationRef
  error.value = null
  noticeMessage.value = ''
  try {
    const note = (confirmNotes[item.notificationRef] || '').trim()
    const updated = await confirmNotification(item.notificationRef, note)
    noticeMessage.value = '已记录收件人显式确认（CONFIRMED）。'
    notifications.value = notifications.value.map(entry =>
      entry.notificationRef === updated.notificationRef ? updated : entry)
  } catch (caught) {
    error.value = caught
  } finally {
    busyRef.value = ''
  }
}

async function retryEmail(item) {
  busyRef.value = item.notificationRef
  error.value = null
  noticeMessage.value = ''
  try {
    const updated = await retryNotificationEmail(item.notificationRef)
    followups.value = followups.value.map(entry =>
      entry.notificationRef === updated.notificationRef ? updated : entry)
    const emailChannel = updated.channels?.find(c => c.channelCode === 'EMAIL')
    noticeMessage.value = emailChannel && emailChannel.statusCode !== 'FAILED'
      ? '邮件已重发并获服务器受理（仅表示已发送，不代表收件人已读或已行动）。'
      : `邮件重发仍失败：${emailChannel?.failureReason || '请检查收件人邮箱或改用人工联系／转发任务卡兜底。'}`
  } catch (caught) {
    error.value = caught
  } finally {
    busyRef.value = ''
  }
}

async function submitFollowup(item) {
  const form = ensureFollowupForm(item.notificationRef)
  if (!form.followupNote.trim()) {
    error.value = new Error('请填写人工联系或任务卡转发的跟进记录。')
    return
  }
  busyRef.value = item.notificationRef
  error.value = null
  noticeMessage.value = ''
  try {
    const updated = await recordNotificationFollowup(item.notificationRef, {
      channelCode: form.channelCode,
      followupNote: form.followupNote.trim(),
    })
    followups.value = followups.value.map(entry =>
      entry.notificationRef === updated.notificationRef ? updated : entry)
    noticeMessage.value = '已登记责任人跟进兜底结果。'
  } catch (caught) {
    error.value = caught
  } finally {
    busyRef.value = ''
  }
}

async function copyTaskCard(item) {
  const text = item?.taskCardText || `${item?.title || ''}\n${item?.summary || ''}`
  try {
    if (navigator?.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    }
    noticeMessage.value = '已复制可转发任务卡内容，可直接粘贴至微信群或短信发送给对方。'
  } catch {
    noticeMessage.value = '已生成任务卡，请手动复制展开卡片内的文本。'
  }
}

onMounted(() => refreshAll())
</script>

<template>
  <div class="page-heading">
    <div>
      <h1>通知与触达中心</h1>
      <p>区分已发送、已送达、已读与收件人已确认四种状态；绝不把“发出”等同于“对方已收到并行动”。</p>
    </div>
    <button class="button secondary" type="button" :disabled="loading" @click="refreshAll">{{ loading ? '刷新中…' : '刷新通知' }}</button>
  </div>

  <!-- 触达渠道与个人邮箱绑定 -->
  <section class="card contact-card">
    <div class="card-header">
      <div>
        <h2>我的触达渠道设置（站内 + 邮件）</h2>
        <p>{{ contact?.smsWechatStatusNotice || '站内与邮件通道已支持；短信与微信服务号需外部凭证接入。' }}</p>
      </div>
      <span class="badge" :class="{ warning: !contact?.smtpConfigured }">
        {{ contact?.smtpConfigured ? 'SMTP 邮件通道已连接' : 'SMTP 未配置（邮件失败将自动转责任人跟进）' }}
      </span>
    </div>
    <form class="form-grid" @submit.prevent="saveContact">
      <div class="field">
        <label for="contact-email">接收通知联系邮箱</label>
        <input id="contact-email" v-model.trim="contactForm.contactEmail" type="email" maxlength="255" placeholder="如 merchant@example.com（不填则邮件触达将转责任人跟进）" />
      </div>
      <div class="field" style="align-self: end;">
        <label style="display: flex; align-items: center; gap: 8px; min-height: 44px;">
          <input v-model="contactForm.emailNotificationEnabled" type="checkbox" style="width: auto; min-height: auto;" />
          开启关键节点邮件提醒
        </label>
      </div>
      <div class="inline-actions">
        <button class="button teal small" type="submit" :disabled="savingContact">{{ savingContact ? '保存中…' : '保存邮箱设置' }}</button>
      </div>
    </form>
  </section>

  <!-- 视角切换 Tab -->
  <div class="tab-bar">
    <button type="button" class="tab-btn" :class="{ active: activeTab === 'inbox' }" @click="activeTab = 'inbox'; loadInbox(1)">
      我的通知（{{ page.total }}）
    </button>
    <button v-if="canManageFollowups" type="button" class="tab-btn" :class="{ active: activeTab === 'followups' }" data-testid="followups-tab-btn" @click="activeTab = 'followups'; loadFollowups(1)">
      触达失败与责任人跟进（{{ followupPage.total }}）
    </button>
  </div>

  <div v-if="error" class="error-banner" role="alert">{{ neutralNotFound(error) ? '目标不可访问。' : errorText(error) }}</div>
  <div v-if="noticeMessage" class="success-banner" role="status">{{ noticeMessage }}</div>

  <!-- Tab 1：我的收件箱 -->
  <template v-if="activeTab === 'inbox'">
    <section class="card">
      <div class="toolbar">
        <div class="field" style="min-width: 150px">
          <label for="notification-unread">阅读状态</label>
          <select id="notification-unread" v-model="filters.unread">
            <option value="">全部</option>
            <option value="true">仅未读</option>
            <option value="false">仅已读</option>
          </select>
        </div>
        <div class="field" style="min-width: 180px">
          <label for="notification-reach-state">四态筛选</label>
          <select id="notification-reach-state" v-model="filters.reachState">
            <option value="">全部状态</option>
            <option value="SENT">已发送（SENT）</option>
            <option value="DELIVERED">已送达（DELIVERED）</option>
            <option value="READ">已读（READ）</option>
            <option value="CONFIRMED">已确认（CONFIRMED）</option>
            <option value="FAILED">发送失败（FAILED）</option>
          </select>
        </div>
        <button class="button secondary" type="button" :disabled="loading" @click="loadInbox(1)">应用筛选</button>
      </div>
    </section>

    <section class="card">
      <div v-if="!loading && !notifications.length" class="empty-state">暂无可见通知。</div>
      <div v-else class="notice-list">
        <article v-for="item in notifications" :key="item.notificationRef" class="notice-card">
          <div class="notice-head">
            <div>
              <strong>{{ item.title }}</strong>
              <p class="muted" style="margin: 4px 0 0; font-size: 13px;">{{ item.summary || '无摘要' }}</p>
            </div>
            <span class="badge" :class="{ warning: item.reachStateCode === 'DELIVERED' || item.reachStateCode === 'SENT' || item.reachStateCode === 'READ', danger: item.reachStateCode === 'FAILED' }">
              {{ REACH_STATE_LABELS[item.reachStateCode] || item.reachStateCode }}
            </span>
          </div>

          <!-- 临期倒计时提示 -->
          <p v-if="item.dueAt" class="countdown-tag" :class="{ overdue: item.overdue || formatCountdown(item.dueAt).overdue }">
            关联截止：{{ formatDate(item.dueAt) }}（{{ formatCountdown(item.dueAt).text }}）
          </p>

          <!-- 四态轨迹：已发送 → 已送达 → 已读 → 已确认 -->
          <div class="timeline" aria-label="通知四态进度">
            <div v-for="step in buildReachTimeline(item)" :key="step.key" class="timeline-step" :class="{ done: step.done }">
              <span class="step-dot"></span>
              <span>{{ step.label }}</span>
              <small v-if="step.time">{{ formatDate(step.time) }}</small>
            </div>
          </div>

          <!-- 渠道投递明细 -->
          <div v-if="item.channels?.length" class="channel-list">
            <div v-for="ch in item.channels" :key="ch.deliveryRef" class="channel-chip" :class="{ failed: ch.statusCode === 'FAILED' }">
              <strong>{{ CHANNEL_LABELS[ch.channelCode] || ch.channelCode }}：</strong>
              <span>{{ CHANNEL_STATUS_LABELS[ch.statusCode] || ch.statusCode }}</span>
              <small v-if="ch.failureReason"> · {{ ch.failureReason }}</small>
            </div>
          </div>

          <p v-if="item.confirmNote" class="muted" style="font-size: 12px; margin: 6px 0 0;">我的确认备注：{{ item.confirmNote }}</p>
          <p class="muted" style="font-size: 12px; margin: 6px 0 0;">
            目标：{{ targetText(item.target) }} · 编号：<span class="code-value">{{ item.notificationRef }}</span>
          </p>

          <div class="inline-actions" style="margin-top: 10px;">
            <button v-if="item.actionPath" class="button teal small" type="button" @click="navigate(item.actionPath)">前往办理</button>
            <button v-if="!item.readAt" class="button secondary small" type="button" :disabled="busyRef === item.notificationRef" @click="markRead(item)">标为已读</button>
            <template v-if="!item.confirmedAt">
              <input v-model.trim="confirmNotes[item.notificationRef]" class="inline-note" placeholder="可选确认备注（如：已看到，马上整改）" maxlength="500" />
              <button class="button teal small" type="button" :disabled="busyRef === item.notificationRef" @click="confirmItem(item)">我已知晓并确认</button>
            </template>
            <button class="button secondary small" type="button" @click="copyTaskCard(item)">复制可转发任务卡</button>
          </div>
        </article>
      </div>
      <PageControls :page="page" :loading="loading" @change="loadInbox" />
    </section>
  </template>

  <!-- Tab 2：触达失败与责任人跟进 -->
  <template v-if="activeTab === 'followups' && canManageFollowups">
    <section class="card">
      <div class="toolbar">
        <div class="field" style="min-width: 180px">
          <label for="followup-status">跟进状态</label>
          <select id="followup-status" v-model="filters.followupStatus">
            <option value="PENDING">待责任人跟进</option>
            <option value="RESOLVED">已人工跟进处理</option>
            <option value="">全部失败记录</option>
          </select>
        </div>
        <button class="button secondary" type="button" :disabled="loading" @click="loadFollowups(1)">查询失败触达</button>
      </div>
    </section>

    <section class="card">
      <div v-if="!loading && !followups.length" class="empty-state">当前范围内暂无待跟进的失败触达记录。</div>
      <div v-else class="notice-list">
        <article v-for="item in followups" :key="item.notificationRef" class="notice-card followup-card">
          <div class="notice-head">
            <div>
              <strong>{{ item.title }}</strong>
              <p class="muted" style="margin: 4px 0 0; font-size: 13px;">
                收件人：<code>{{ item.recipientLoginIdentifier || item.recipientAccountRef }}</code> · {{ item.summary }}
              </p>
            </div>
            <span class="badge" :class="{ danger: item.followupStatusCode === 'PENDING' }">
              {{ FOLLOWUP_STATUS_LABELS[item.followupStatusCode] || item.followupStatusCode }}
            </span>
          </div>

          <div v-if="item.channels?.length" class="channel-list">
            <div v-for="ch in item.channels" :key="ch.deliveryRef" class="channel-chip" :class="{ failed: ch.statusCode === 'FAILED' }">
              <strong>{{ CHANNEL_LABELS[ch.channelCode] || ch.channelCode }}（第 {{ ch.attemptCount }} 次）：</strong>
              <span>{{ CHANNEL_STATUS_LABELS[ch.statusCode] || ch.statusCode }}</span>
              <span v-if="ch.failureCode"> [{{ ch.failureCode }}]</span>
              <small v-if="ch.failureReason"> · {{ ch.failureReason }}</small>
            </div>
          </div>

          <details class="task-card-preview">
            <summary>查看可转发任务卡兜底内容</summary>
            <pre class="task-card-pre">{{ item.taskCardText }}</pre>
          </details>

          <p v-if="item.followupStatusCode === 'RESOLVED'" class="info-banner" style="margin: 10px 0 0;">
            已由责任人通过「{{ FOLLOWUP_CHANNEL_LABELS[item.followupChannelCode] || item.followupChannelCode }}」于 {{ formatDate(item.followupAt) }} 处理：{{ item.followupNote }}
          </p>

          <div class="followup-actions">
            <div class="inline-actions">
              <button class="button secondary small" type="button" :disabled="busyRef === item.notificationRef" @click="retryEmail(item)">重发邮件</button>
              <button class="button secondary small" type="button" @click="copyTaskCard(item)">复制任务卡转发</button>
            </div>
            <form class="form-grid" style="margin-top: 10px;" @submit.prevent="submitFollowup(item)">
              <div class="field">
                <label>责任人兜底方式</label>
                <select v-model="ensureFollowupForm(item.notificationRef).channelCode">
                  <option value="MANUAL_CONTACT">人工电话／现场联系</option>
                  <option value="TASK_CARD_FORWARDED">已转发任务卡（微信群／线下）</option>
                </select>
              </div>
              <div class="field">
                <label>跟进结果说明</label>
                <input v-model.trim="ensureFollowupForm(item.notificationRef).followupNote" required maxlength="500" placeholder="如：已现场口头通知摊主并将任务卡转发至摊主微信" />
              </div>
              <button class="button teal small" type="submit" :disabled="busyRef === item.notificationRef">登记人工跟进完成</button>
            </form>
          </div>
        </article>
      </div>
      <PageControls :page="followupPage" :loading="loading" @change="loadFollowups" />
    </section>
  </template>
</template>

<style scoped>
.tab-bar { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 16px; }
.tab-btn { min-height: 40px; padding: 8px 16px; border: 1px solid var(--line-strong); border-radius: 999px; background: var(--surface); color: var(--navy); font-weight: 700; }
.tab-btn.active { background: var(--navy); color: white; border-color: var(--navy); }
.notice-list { display: grid; gap: 14px; }
.notice-card { padding: 16px; border: 1px solid var(--line); border-radius: 12px; background: var(--surface); }
.followup-card { border-color: #ebc3c0; }
.notice-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 10px; flex-wrap: wrap; }
.countdown-tag { display: inline-block; padding: 4px 10px; border-radius: 999px; background: var(--amber-soft); color: var(--amber); font-size: 12px; font-weight: 700; margin: 8px 0 0; }
.countdown-tag.overdue { background: var(--danger-soft); color: var(--danger); }
.timeline { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 8px; margin: 12px 0; padding: 10px; border-radius: 10px; background: var(--paper); }
.timeline-step { display: grid; gap: 2px; font-size: 12px; color: var(--muted); }
.timeline-step.done { color: #176a54; font-weight: 700; }
.timeline-step small { font-size: 11px; font-weight: 400; overflow-wrap: anywhere; }
.step-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--line-strong); margin-bottom: 2px; }
.timeline-step.done .step-dot { background: var(--teal); }
.channel-list { display: grid; gap: 6px; margin-top: 8px; }
.channel-chip { padding: 7px 10px; border-radius: 8px; background: #f2f8f7; font-size: 12px; color: var(--navy); }
.channel-chip.failed { background: var(--danger-soft); color: var(--danger); }
.inline-note { flex: 1 1 180px; min-height: 36px; padding: 6px 10px; border: 1px solid var(--line-strong); border-radius: 8px; font-size: 13px; }
.task-card-preview { margin-top: 10px; font-size: 12px; }
.task-card-preview summary { cursor: pointer; color: var(--teal); font-weight: 700; }
.task-card-pre { margin: 8px 0 0; padding: 10px; border-radius: 8px; background: var(--paper); white-space: pre-wrap; overflow-wrap: anywhere; font-family: inherit; }
.followup-actions { margin-top: 12px; padding-top: 12px; border-top: 1px solid var(--line); }
@media (max-width: 650px) {
  .timeline { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
