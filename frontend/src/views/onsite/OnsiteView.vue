<script setup>
import { computed, markRaw, onBeforeUnmount, onMounted, reactive, ref, toRaw } from 'vue'
import PageControls from '../../components/PageControls.vue'
import MerchantOnboardingGuide from '../../components/MerchantOnboardingGuide.vue'
import PublicationPanel from '../../components/PublicationPanel.vue'
import BatchPublicationPanel from '../../components/BatchPublicationPanel.vue'
import * as api from '../../api/onsite.js'
import { getApplication } from '../../api/admission.js'
import { getMarket } from '../../api/market.js'
import { getMerchantCertifications, listMerchants } from '../../api/merchant.js'
import { authState } from '../../stores/auth.js'
import { navigate } from '../../router/index.js'
import { errorText, formatDate, localDateTime, toIso } from '../../shared/view.js'
import {
  QUICK_INSPECTION_TEMPLATES,
  QUICK_REVIEW_CLOSE_REASON,
  RELATIVE_DEADLINE_PRESETS,
  buildCheckinCodeSvg,
  canAllocate,
  canAttend,
  canCloseRectification,
  canConfirmAttendance,
  canInspect,
  canReviewRectification,
  canSubmitRectification,
  computeRelativeDeadline,
  factData,
  formatCountdown,
  onsiteEnded,
  onsiteHost,
  onsiteLabels,
  parseCheckinCode,
} from '../../shared/onsite.js'
import {
  createOfflineId,
  enqueueOfflineTask,
  flushOfflineTasks,
  isNetworkError,
  listOfflineTasks,
  loadRosterSnapshot,
  removeOfflineTask,
  saveRosterSnapshot,
  summarizeForeignOfflineTasks,
} from '../../shared/onsiteOffline.js'

const props = defineProps({ route: { type: Object, required: true } })
const role = computed(() => authState.context?.role)
const currentAccountRef = computed(() => authState.context?.accountRef || '')
const currentOrganizerRef = computed(() => authState.context?.organizer?.ref || '')
const host = computed(() => onsiteHost(role.value))
const admin = computed(() => role.value === 'ORGANIZER_ADMIN')
const merchant = computed(() => role.value === 'FOOD_MERCHANT')

const marketRef = ref(props.route.marketRef || authState.context?.market?.ref || '')
const accessibleMarkets = ref([])
const candidates = ref([])
const emptyPage = () => ({ records: [], total: 0, pageNum: 1, pages: 0 })
const page = ref(emptyPage()), booths = ref(emptyPage()), inspections = ref(emptyPage()), cases = ref(emptyPage()), history = ref(emptyPage())
const site = ref(null), item = ref(null), policy = ref(null), market = ref(null), application = ref(null)
const onboardingStatus = ref(null), onboardingLoaded = ref(false)
const merchantOnboardingReady = computed(() => !merchant.value || Boolean(onboardingStatus.value?.subjectUsable && onboardingStatus.value?.qualificationUsable))

const authorized = ref(false), busy = ref(false), error = ref(null), notice = ref('')
const isOnline = ref(typeof navigator === 'undefined' ? true : navigator.onLine)
const lastSyncedAt = ref('')
const usingOfflineRoster = ref(false)
const offlineTasks = ref([])
const foreignOfflineSummary = ref({ total: 0, otherAccountCount: 0, legacyUnownedCount: 0 })
const flushingOffline = ref(false)

// 定位与筛选状态
const filterKeyword = ref('')
const filterStage = ref('ALL')
const scanOpen = ref(false)
const scanCodeInput = ref('')
const scanFeedback = ref('')
const scanResult = ref(null)
const cameraActive = ref(false)
const videoEl = ref(null)
let mediaStream = null
let scanTimer = null

// 表单模型
const booth = reactive({ code: '', label: '' })
const allocation = reactive({ applicationRef: '', boothRef: '', reasonSummary: '现场核验当前允许参加决定后分配本场摊位' })
const policyForm = reactive({ deadlineLimitAt: '', reasonSummary: '' })
const attendance = reactive({ kindCode: 'NORMAL', occurredAt: localDateTime(), basisSummary: '现场核对摊主本人与摊位一致' })
const confirmation = reactive({ conclusionCode: 'CONFIRM', reasonSummary: '已复核到场事实与当前资格' })
const disposition = reactive({ conclusionCode: 'PAUSE', reasonSummary: '' })
const inspection = reactive({ outcomeCode: 'ABNORMAL', occurredAt: localDateTime(), factsSummary: '', files: [] })
const rectify = reactive({ inspectionRef: '', requirementSummary: '', evidenceRequired: true, dueAt: '', relativePresetCode: '', boundaryHint: '' })
const submission = reactive({ explanation: '', files: [] })
const review = reactive({ conclusionCode: 'CLOSE', reasonSummary: QUICK_REVIEW_CLOSE_REASON })
const deadline = reactive({ dueAt: '', reasonSummary: '' })
const reason = ref('')
const showAdvancedPolicy = ref(false)
const showManualMarketInput = ref(false)
const showManualAppInput = ref(false)
const entryReminderNote = ref('')

const ended = computed(() => onsiteEnded(site.value) || ['FACT_ENDED', 'CANCELED', 'TERMINATED'].includes(market.value?.lifecycleStatus))
const enabledHost = computed(() => host.value && authorized.value)
const physical = computed(() => enabledHost.value && !ended.value)
const pendingOfflineCount = computed(() => offlineTasks.value.filter(t => t.status !== 'DELIVERED').length)
const activeMarketSummary = computed(() => accessibleMarkets.value.find(m => m.marketRef === marketRef.value) || null)
const marketPlannedEndAt = computed(() => site.value?.marketPlannedEndAt || market.value?.plannedEndAt || activeMarketSummary.value?.plannedEndAt || null)
const checkinQrSvg = computed(() => (site.value?.checkinCode ? buildCheckinCodeSvg(site.value.checkinCode) : ''))

const label = value => onsiteLabels[value] || value
const utc = value => toIso(value)?.replace(/Z$/, '')
const paging = pageNum => ({ pageNum, pageSize: 20 })

const STAGE_TABS = [
  { code: 'ALL', label: '全部摊位' },
  { code: 'WAITING_CHECKIN', label: '待入场' },
  { code: 'ACTIVE', label: '营业中' },
  { code: 'RECTIFYING', label: '整改中' },
  { code: 'PENDING_RECHECK', label: '待复查' },
  { code: 'ABSENT', label: '异常／暂停' },
]

function countdownOf(dueAt) {
  return formatCountdown(dueAt)
}

function fileStatusLabel(status) {
  return ({
    PENDING_UPLOAD: '待发送（离线暂存）',
    UPLOADING: '发送中…',
    UPLOADED: '已送达待提交',
    SUBMITTED: '已送达并落库',
    FAILED: '上传失败',
  })[status] || status
}

function queueStatusLabel(status) {
  return ({
    PENDING_OFFLINE: '离线已暂存（待发送）',
    SENDING: '正在补发…',
    DELIVERED: '已送达服务端',
    FAILED: '补发失败（请检查后重试）',
  })[status] || status
}

function ownerContext() {
  return {
    ownerAccountRef: currentAccountRef.value,
    ownerOrganizerRef: currentOrganizerRef.value,
    ownerRole: role.value || '',
  }
}

async function refreshOfflineQueue() {
  const owner = ownerContext()
  const scopeFilter = {
    marketRef: !props.route.onsiteRef ? marketRef.value : undefined,
    onsiteRef: props.route.onsiteRef || undefined,
  }
  offlineTasks.value = await listOfflineTasks({ ...owner, ...scopeFilter })
  foreignOfflineSummary.value = await summarizeForeignOfflineTasks({ ...owner, ...scopeFilter })
}

async function run(action) {
  busy.value = true; error.value = null; notice.value = ''
  try { await action() }
  catch (e) {
    error.value = e
    if ([403, 404].includes(e.status)) {
      authorized.value = false; site.value = null; item.value = null
      history.value = emptyPage(); inspections.value = emptyPage(); cases.value = emptyPage()
    } else if (site.value && !isNetworkError(e)) {
      try {
        site.value = await api.getOnsite(site.value.onsiteRef)
        if (item.value) item.value = await api.getRectification(item.value.rectificationRef)
      } catch {
        authorized.value = false; site.value = null; item.value = null
      }
    }
  } finally { busy.value = false }
}

async function loadAccessibleMarkets() {
  if (!host.value) return
  try {
    accessibleMarkets.value = await api.listAccessibleOnsiteMarkets()
    if (!marketRef.value && accessibleMarkets.value.length > 0) {
      marketRef.value = accessibleMarkets.value[0].marketRef
    }
  } catch (e) {
    if (!isNetworkError(e)) throw e
  }
}

async function loadList(pageNum = 1) {
  authorized.value = false
  if (host.value && !marketRef.value) {
    page.value = emptyPage()
    return
  }
  try {
    const query = merchant.value
      ? paging(pageNum)
      : {
          pageNum,
          pageSize: 20,
          keyword: filterKeyword.value || undefined,
          stage: filterStage.value !== 'ALL' ? filterStage.value : undefined,
        }
    page.value = await api.listOnsite(merchant.value ? null : marketRef.value, query)
    authorized.value = host.value
    usingOfflineRoster.value = false
    lastSyncedAt.value = new Date().toISOString()
    if (host.value && marketRef.value && !filterKeyword.value && filterStage.value === 'ALL') {
      saveRosterSnapshot(marketRef.value, page.value.records || [], lastSyncedAt.value, ownerContext())
    }
  } catch (e) {
    if (host.value && marketRef.value && isNetworkError(e)) {
      const cached = loadRosterSnapshot(marketRef.value, ownerContext())
      if (cached) {
        const kw = filterKeyword.value.trim().toLowerCase()
        const filtered = (cached.records || []).filter(r => {
          if (!kw) return true
          return [r.merchantName, r.merchantRef, r.onsiteRef, r.currentAllocation?.boothCode, r.currentAllocation?.boothLabel]
            .some(v => String(v || '').toLowerCase().includes(kw))
        })
        page.value = { records: filtered, total: filtered.length, pageNum: 1, pages: 1 }
        lastSyncedAt.value = cached.syncedAt || ''
        usingOfflineRoster.value = true
        authorized.value = true
        notice.value = '当前处于弱网或离线状态，正在展示最近一次同步的现场名单（仅供定位参考，待核事实不放行经营）。'
        return
      }
    }
    throw e
  }
}

async function loadBooths(pageNum = 1) { booths.value = await api.listBooths(marketRef.value, { pageNum, pageSize: 50 }) }
async function loadCandidates() {
  try { candidates.value = await api.listAllocationCandidates(marketRef.value) }
  catch (e) { if (!isNetworkError(e)) candidates.value = [] }
}
async function loadPolicy() {
  try { policy.value = await api.getDeadlinePolicy(marketRef.value) }
  catch (e) { if (e.status === 404) policy.value = null; else if (!isNetworkError(e)) throw e }
}
async function loadHostScope() {
  if (usingOfflineRoster.value) return
  await Promise.all([loadBooths(), loadPolicy(), loadCandidates()])
  if (admin.value) {
    try { market.value = await getMarket(marketRef.value) } catch { /* ignore */ }
  }
}
async function loadHistory(pageNum = 1) { history.value = await api.getOnsiteHistory(site.value.onsiteRef, paging(pageNum)) }
async function loadInspections(pageNum = 1) { inspections.value = await api.listInspections(site.value.onsiteRef, paging(pageNum)) }
async function loadCases(pageNum = 1) {
  cases.value = await api.listRectifications(site.value.onsiteRef, paging(pageNum))
  if (!item.value && cases.value.records?.length) {
    const activeCase = cases.value.records.find(c => c.stateCode !== 'CLOSED') || cases.value.records[0]
    if (activeCase) selectCase(activeCase)
  }
}

async function refreshDetails() {
  site.value = await api.getOnsite(props.route.onsiteRef)
  authorized.value = host.value
  marketRef.value = site.value.marketRef
  lastSyncedAt.value = site.value.serverVerifiedAt || new Date().toISOString()
  await Promise.all([loadInspections(), loadCases(), loadHistory()])
  if (item.value) {
    try { item.value = await api.getRectification(item.value.rectificationRef) } catch { /* keep */ }
  }
}

async function initialize() {
  if (!host.value && !merchant.value) throw new Error('当前身份没有现场履约入口。')
  await refreshOfflineQueue()
  if (props.route.onsiteRef) {
    await refreshDetails()
  } else if (merchant.value) {
    try {
      let ownRef = authState.context?.merchantRef || ''
      if (!ownRef) {
        const list = await listMerchants({ pageNum: 1, pageSize: 1 })
        ownRef = list?.records?.[0]?.merchantRef || ''
      }
      onboardingStatus.value = ownRef ? await getMerchantCertifications(ownRef) : null
    } catch {
      onboardingStatus.value = null
    } finally {
      onboardingLoaded.value = true
    }
    if (!onboardingStatus.value?.merchantRef) {
      page.value = emptyPage()
      return
    }
    try {
      await loadList()
    } catch (e) {
      if (merchantOnboardingReady.value) throw e
      page.value = emptyPage()
    }
  } else {
    await loadAccessibleMarkets()
    await loadList()
  }
  if (host.value && marketRef.value && authorized.value) await loadHostScope()
  await refreshOfflineQueue()
}

function switchMarket(ref) {
  marketRef.value = ref
  filterKeyword.value = ''
  filterStage.value = 'ALL'
  scanResult.value = null
  navigate(`/markets/${ref}/onsite`)
  run(async () => {
    await loadList()
    if (authorized.value) await loadHostScope()
    await refreshOfflineQueue()
  })
}

function selectStage(stageCode) {
  filterStage.value = stageCode
  run(() => loadList(1))
}

async function doLookup() {
  const code = parseCheckinCode(scanCodeInput.value)
  if (!code) return
  scanFeedback.value = ''
  scanResult.value = null
  if (usingOfflineRoster.value || !isOnline.value) {
    const kw = code.replace(/^ONS:/i, '').toLowerCase()
    const hit = (page.value.records || []).find(r =>
      r.onsiteRef.toLowerCase() === kw || String(r.currentAllocation?.boothCode || '').toLowerCase() === kw || String(r.merchantName || '').toLowerCase().includes(kw))
    if (hit) {
      scanResult.value = { matched: true, matchedBy: 'OFFLINE_CACHE', notice: '离线缓存定位仅供寻找摊位，资格与到场放行须联网由服务端核验。', participation: hit }
    } else {
      scanFeedback.value = '离线缓存名单中未找到匹配摊位或商户。'
    }
    return
  }
  const res = await api.lookupOnsite(marketRef.value, code)
  scanResult.value = res
  if (!res.matched) {
    scanFeedback.value = `未在本场找到匹配「${code}」的摊位或商户。`
  }
}

async function startCameraScan() {
  stopCameraScan()
  scanFeedback.value = ''
  if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
    scanFeedback.value = '当前浏览器不支持摄像头调用，请直接使用下方摊位号／入场码输入框定位。'
    return
  }
  try {
    mediaStream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } })
    cameraActive.value = true
    setTimeout(async () => {
      if (videoEl.value && mediaStream) {
        videoEl.value.srcObject = mediaStream
        await videoEl.value.play().catch(() => {})
        if ('BarcodeDetector' in window) {
          const detector = new window.BarcodeDetector({ formats: ['qr_code'] })
          scanTimer = setInterval(async () => {
            if (!videoEl.value) return
            try {
              const codes = await detector.detect(videoEl.value)
              if (codes.length && codes[0].rawValue) {
                scanCodeInput.value = codes[0].rawValue
                stopCameraScan()
                await run(doLookup)
              }
            } catch { /* ignore frame error */ }
          }, 500)
        } else {
          scanFeedback.value = '摄像头已开启，但当前内核不支持原生二维码识别，请直接在下方输入摊位号或定位码。'
        }
      }
    }, 100)
  } catch {
    scanFeedback.value = '无法访问摄像头权限，请使用下方摊位号／入场码输入框定位商户。'
  }
}

function stopCameraScan() {
  if (scanTimer) { clearInterval(scanTimer); scanTimer = null }
  if (mediaStream) { mediaStream.getTracks().forEach(t => t.stop()); mediaStream = null }
  cameraActive.value = false
}

// 快捷相对时限选择（明确仅作参考示例，须由现场责任人确认）
function pickRelativePreset(presetCode) {
  const computedDeadline = computeRelativeDeadline(presetCode, {
    now: new Date(),
    marketPlannedEndAt: marketPlannedEndAt.value,
    policyLimitAt: policy.value?.deadlineLimitAt || null,
  })
  rectify.relativePresetCode = presetCode
  rectify.dueAt = computedDeadline.localInput
  rectify.boundaryHint = computedDeadline.cappedBy
    ? `已按「${computedDeadline.cappedBy}」自动收紧截止时间，请责任人核对确认。`
    : '已按所选快捷相对时限预填建议时间，请结合问题严重程度确认或手动微调。'
}

// 多图拍照/相册选择直传（含弱网离线自动暂存 Blob 与逐张状态展示）
async function uploadMultiple(event, target) {
  const selected = Array.from(event.target.files || [])
  event.target.value = ''
  if (!selected.length) return
  if (target.files.length + selected.length > 10) {
    error.value = new Error('每次提交最多附加 10 张照片或 PDF 证据。')
    return
  }
  error.value = null
  notice.value = ''

  for (const file of selected) {
    const entry = reactive({
      localId: createOfflineId(),
      name: file.name,
      type: file.type,
      size: file.size,
      blob: markRaw(file),
      fileRef: null,
      status: isOnline.value ? 'UPLOADING' : 'PENDING_UPLOAD',
      errorMsg: '',
    })
    target.files.push(entry)

    if (!isOnline.value) {
      notice.value = '当前处于离线状态，照片已暂存待发送，点击提交后将保存至离线队列，恢复联网可自动补传。'
      continue
    }

    try {
      const receipt = await api.uploadOnsiteFile(file)
      entry.fileRef = receipt.fileRef
      entry.status = 'UPLOADED'
      entry.blob = null
    } catch (e) {
      if (isNetworkError(e)) {
        entry.status = 'PENDING_UPLOAD'
        entry.errorMsg = '网络波动，已转为本地暂存待补发'
        notice.value = '部分照片因弱网未能即时上传，已转为本地暂存；提交后恢复网络可自动补发。'
      } else {
        entry.status = 'FAILED'
        entry.errorMsg = errorText(e)
      }
    }
  }
}

async function submitAttendance() {
  const owner = ownerContext()
  const idempotencyKey = createOfflineId()
  const effectiveKind = !isOnline.value ? 'OFFLINE_PENDING' : attendance.kindCode
  const frozenPayload = {
    expectedVersion: site.value.version,
    kindCode: effectiveKind,
    occurredAt: utc(attendance.occurredAt),
    basisSummary: attendance.basisSummary,
  }
  if (!isOnline.value) {
    await enqueueOfflineTask({
      ...owner,
      idempotencyKey,
      attemptSubmitted: false,
      kind: 'OFFLINE_ATTENDANCE',
      marketRef: site.value.marketRef,
      onsiteRef: site.value.onsiteRef,
      targetRef: site.value.onsiteRef,
      title: `离线待核到场记录 · ${site.value.currentAllocation?.boothCode || site.value.merchantName}`,
      payload: frozenPayload,
      files: [],
    })
    await refreshOfflineQueue()
    notice.value = '已保存为离线待核到场事实（待发送）；联网恢复后补发并由服务端重校验，未确认前不放行经营。'
    return
  }
  try {
    await api.commandOnsite(site.value.onsiteRef, 'attendance', frozenPayload, idempotencyKey)
  } catch (e) {
    if (isNetworkError(e)) {
      await enqueueOfflineTask({
        ...owner,
        idempotencyKey,
        attemptSubmitted: true,
        kind: 'OFFLINE_ATTENDANCE',
        marketRef: site.value.marketRef,
        onsiteRef: site.value.onsiteRef,
        targetRef: site.value.onsiteRef,
        title: `待确认重放到场记录 · ${site.value.currentAllocation?.boothCode || site.value.merchantName}`,
        payload: frozenPayload,
        files: [],
      })
      await refreshOfflineQueue()
      notice.value = '网络中断或响应丢失，已保留原幂等键与原请求指纹转入离线队列（待发送），恢复联网后可幂等补发。'
      return
    }
    throw e
  }
  try {
    await refreshDetails()
    notice.value = '到场记录已送达服务端。'
  } catch {
    notice.value = '到场记录已送达服务端，页面刷新稍后重试即可同步最新状态。'
  }
}

async function submitInspection() {
  const owner = ownerContext()
  const idempotencyKey = createOfflineId()
  const hasOfflineFiles = inspection.files.some(f => !f.fileRef)
  const basePayload = {
    expectedVersion: site.value.version,
    outcomeCode: inspection.outcomeCode,
    occurredAt: utc(inspection.occurredAt),
    factsSummary: inspection.factsSummary,
  }
  if (!isOnline.value || hasOfflineFiles) {
    await enqueueOfflineTask({
      ...owner,
      idempotencyKey,
      attemptSubmitted: false,
      kind: 'INSPECTION',
      marketRef: site.value.marketRef,
      onsiteRef: site.value.onsiteRef,
      targetRef: site.value.onsiteRef,
      title: `现场巡查（${label(inspection.outcomeCode)}）· ${site.value.currentAllocation?.boothCode || site.value.merchantName}`,
      payload: basePayload,
      files: inspection.files.map(f => ({ ...toRaw(f), blob: f.blob ? toRaw(f.blob) : null })),
    })
    inspection.files = []
    inspection.factsSummary = ''
    await refreshOfflineQueue()
    notice.value = '巡查事实与照片已离线保存（待发送），未丢数据；网络恢复后点击“立即补发离线队列”即可自动上传照片并送达服务端。'
    return
  }
  const frozenPayload = {
    ...basePayload,
    fileRefs: inspection.files.map(f => f.fileRef),
  }
  let created
  try {
    created = await api.commandOnsite(site.value.onsiteRef, 'inspections', frozenPayload, idempotencyKey)
  } catch (e) {
    if (isNetworkError(e)) {
      await enqueueOfflineTask({
        ...owner,
        idempotencyKey,
        attemptSubmitted: true,
        kind: 'INSPECTION',
        marketRef: site.value.marketRef,
        onsiteRef: site.value.onsiteRef,
        targetRef: site.value.onsiteRef,
        title: `现场巡查（${label(inspection.outcomeCode)}）· ${site.value.currentAllocation?.boothCode || site.value.merchantName}`,
        payload: frozenPayload,
        files: inspection.files.map(f => ({ ...toRaw(f), blob: f.blob ? toRaw(f.blob) : null })),
      })
      inspection.files = []
      inspection.factsSummary = ''
      await refreshOfflineQueue()
      notice.value = '网络中断或响应丢失，巡查记录与证据已按原幂等键与原请求指纹转入离线队列（待发送），恢复联网后可幂等补发。'
      return
    }
    throw e
  }
  inspection.files = []
  inspection.factsSummary = ''
  if (created.outcomeCode === 'ABNORMAL' && !ended.value) {
    rectify.inspectionRef = created.inspectionRef
    rectify.requirementSummary = created.factsSummary
  }
  try {
    await refreshDetails()
    notice.value = '巡查记录与证据已送达服务端；如发现异常可直接下方选择相对时限下达整改。'
  } catch {
    notice.value = '巡查记录与证据已送达服务端，页面刷新稍后重试即可同步最新列表。'
  }
}

async function issueRectification() {
  if (!rectify.dueAt) {
    throw new Error('请先点选快捷相对时限或填写明确整改截止时间并确认。')
  }
  const owner = ownerContext()
  const idempotencyKey = createOfflineId()
  const targetInspectionRef = rectify.inspectionRef
  const frozenPayload = {
    expectedVersion: site.value.version,
    requirementSummary: rectify.requirementSummary,
    evidenceRequired: rectify.evidenceRequired,
    dueAt: utc(rectify.dueAt),
    relativePresetCode: rectify.relativePresetCode || 'CUSTOM',
  }
  if (!isOnline.value) {
    await enqueueOfflineTask({
      ...owner,
      idempotencyKey,
      attemptSubmitted: false,
      kind: 'RECTIFICATION',
      marketRef: site.value.marketRef,
      onsiteRef: site.value.onsiteRef,
      targetRef: targetInspectionRef,
      title: `下达整改 · ${site.value.currentAllocation?.boothCode || site.value.merchantName}`,
      payload: frozenPayload,
      files: [],
    })
    rectify.inspectionRef = ''
    rectify.requirementSummary = ''
    rectify.dueAt = ''
    rectify.relativePresetCode = ''
    await refreshOfflineQueue()
    notice.value = '整改要求已离线暂存（待发送），网络恢复后补发并自动触发通知。'
    return
  }
  let result
  try {
    result = await api.createRectification(targetInspectionRef, frozenPayload, idempotencyKey)
  } catch (e) {
    if (isNetworkError(e)) {
      await enqueueOfflineTask({
        ...owner,
        idempotencyKey,
        attemptSubmitted: true,
        kind: 'RECTIFICATION',
        marketRef: site.value.marketRef,
        onsiteRef: site.value.onsiteRef,
        targetRef: targetInspectionRef,
        title: `下达整改 · ${site.value.currentAllocation?.boothCode || site.value.merchantName}`,
        payload: frozenPayload,
        files: [],
      })
      rectify.inspectionRef = ''
      rectify.requirementSummary = ''
      rectify.dueAt = ''
      rectify.relativePresetCode = ''
      rectify.boundaryHint = ''
      await refreshOfflineQueue()
      notice.value = '网络中断或响应丢失，整改要求已按原幂等键与原请求指纹转入离线队列（待发送），恢复后可幂等补发。'
      return
    }
    throw e
  }
  rectify.inspectionRef = ''
  rectify.requirementSummary = ''
  rectify.dueAt = ''
  rectify.relativePresetCode = ''
  rectify.boundaryHint = ''
  try {
    await refreshDetails()
    selectCase(result)
    notice.value = '整改要求已送达并已向商户发出站内／邮件通知（原异常巡查保留不变）。'
  } catch {
    selectCase(result)
    notice.value = '整改要求已送达服务端，页面刷新稍后重试即可同步最新状态。'
  }
}

function selectCase(value) {
  item.value = value
  submission.explanation = ''
  submission.files = []
  review.conclusionCode = value?.evidenceComplete ? 'CLOSE' : 'CONTINUE_RECTIFICATION'
  review.reasonSummary = value?.evidenceComplete ? QUICK_REVIEW_CLOSE_REASON : ''
}

async function caseCommand(command, body, idempotencyKey) {
  const value = await api.commandRectification(
    item.value.rectificationRef,
    command,
    { expectedVersion: item.value.version, ...body },
    idempotencyKey,
  )
  item.value = value
  await refreshDetails()
  notice.value = value.stateCode === 'WAITING_RECHECK' && !value.evidenceComplete
    ? '说明已保留，必要证据尚缺，维持等待主办方复查，不能关闭。'
    : value.stateCode === 'CLOSED'
      ? '人工复查已通过并关闭整改，原巡查异常事实仍完整保留。'
      : '整改操作已送达并追加记录。'
}

async function quickCloseRectification() {
  const closeReason = (review.reasonSummary || '').trim() || QUICK_REVIEW_CLOSE_REASON
  await caseCommand('reviews', { conclusionCode: 'CLOSE', reasonSummary: closeReason })
}

async function submitEvidence() {
  const owner = ownerContext()
  const idempotencyKey = createOfflineId()
  const targetRectRef = item.value.rectificationRef
  const hasOfflineFiles = submission.files.some(f => !f.fileRef)
  const basePayload = {
    expectedVersion: item.value.version,
    explanation: submission.explanation,
  }
  if (!isOnline.value || hasOfflineFiles) {
    await enqueueOfflineTask({
      ...owner,
      idempotencyKey,
      attemptSubmitted: false,
      kind: 'MERCHANT_SUBMISSION',
      marketRef: site.value.marketRef,
      onsiteRef: site.value.onsiteRef,
      targetRef: targetRectRef,
      title: `商户整改回传 · ${targetRectRef}`,
      payload: basePayload,
      files: submission.files.map(f => ({ ...toRaw(f), blob: f.blob ? toRaw(f.blob) : null })),
    })
    submission.files = []
    submission.explanation = ''
    await refreshOfflineQueue()
    notice.value = '整改说明与照片已离线保存（待发送），恢复联网后点击“立即补发离线队列”即可补传并送达服务端。'
    return
  }
  const frozenPayload = {
    ...basePayload,
    fileRefs: submission.files.map(f => f.fileRef),
  }
  let value
  try {
    value = await api.commandRectification(targetRectRef, 'submissions', frozenPayload, idempotencyKey)
  } catch (e) {
    if (isNetworkError(e)) {
      await enqueueOfflineTask({
        ...owner,
        idempotencyKey,
        attemptSubmitted: true,
        kind: 'MERCHANT_SUBMISSION',
        marketRef: site.value.marketRef,
        onsiteRef: site.value.onsiteRef,
        targetRef: targetRectRef,
        title: `商户整改回传 · ${targetRectRef}`,
        payload: frozenPayload,
        files: submission.files.map(f => ({ ...toRaw(f), blob: f.blob ? toRaw(f.blob) : null })),
      })
      submission.files = []
      submission.explanation = ''
      await refreshOfflineQueue()
      notice.value = '网络中断或响应丢失，整改照片与说明已按原幂等键与原请求指纹转入离线队列（待发送），恢复后可幂等补发。'
      return
    }
    throw e
  }
  item.value = value
  submission.files = []
  submission.explanation = ''
  try {
    await refreshDetails()
    notice.value = value.stateCode === 'WAITING_RECHECK' && !value.evidenceComplete
      ? '说明已保留，必要证据尚缺，维持等待主办方复查，不能关闭。'
      : '整改操作已送达并追加记录。'
  } catch {
    notice.value = '整改回传已送达服务端，页面刷新稍后重试即可同步最新状态。'
  }
}

async function flushQueueNow() {
  if (flushingOffline.value) return
  const actorRef = currentAccountRef.value
  const actorOrgRef = currentOrganizerRef.value
  if (!actorRef) return
  flushingOffline.value = true
  error.value = null
  try {
    const result = await flushOfflineTasks({
      currentAccountRef: actorRef,
      currentOrganizerRef: actorOrgRef,
      getCurrentAccountRef: () => authState.context?.accountRef || '',
      uploadFile: file => api.uploadOnsiteFile(file),
      preparePayload: async (task, uploadedFileRefs) => {
        if (task.kind === 'INSPECTION') {
          const latest = await api.getOnsite(task.onsiteRef)
          return { ...task.payload, expectedVersion: latest.version, fileRefs: uploadedFileRefs }
        }
        if (task.kind === 'RECTIFICATION') {
          const latest = await api.getOnsite(task.onsiteRef)
          return { ...task.payload, expectedVersion: latest.version }
        }
        if (task.kind === 'MERCHANT_SUBMISSION') {
          const latestCase = await api.getRectification(task.targetRef)
          return { ...task.payload, expectedVersion: latestCase.version, fileRefs: uploadedFileRefs }
        }
        if (task.kind === 'OFFLINE_ATTENDANCE') {
          const latest = await api.getOnsite(task.onsiteRef)
          return { ...task.payload, kindCode: 'OFFLINE_PENDING', expectedVersion: latest.version }
        }
        throw new Error('未知离线任务类型')
      },
      executeTask: async (task) => {
        if (task.kind === 'INSPECTION') {
          return api.commandOnsite(task.onsiteRef, 'inspections', task.payload, task.idempotencyKey)
        }
        if (task.kind === 'RECTIFICATION') {
          return api.createRectification(task.targetRef, task.payload, task.idempotencyKey)
        }
        if (task.kind === 'MERCHANT_SUBMISSION') {
          return api.commandRectification(task.targetRef, 'submissions', task.payload, task.idempotencyKey)
        }
        if (task.kind === 'OFFLINE_ATTENDANCE') {
          return api.commandOnsite(task.onsiteRef, 'attendance', task.payload, task.idempotencyKey)
        }
        throw new Error('未知离线任务类型')
      },
      filter: {
        ownerAccountRef: actorRef,
        ownerOrganizerRef: actorOrgRef,
        marketRef: !props.route.onsiteRef ? marketRef.value : undefined,
        onsiteRef: props.route.onsiteRef || undefined,
      },
      onUpdate: () => { refreshOfflineQueue() },
    })
    await refreshOfflineQueue()
    if (result.delivered > 0) {
      if (props.route.onsiteRef) await refreshDetails()
      else await loadList()
    }
    if (result.total > 0) {
      notice.value = `离线补发完成：已送达 ${result.delivered} 条，仍待发送 ${result.pending} 条，失败 ${result.failed} 条。`
    }
  } finally {
    flushingOffline.value = false
  }
}

async function clearDeliveredOffline() {
  const owner = ownerContext()
  for (const t of offlineTasks.value.filter(x => x.status === 'DELIVERED')) {
    await removeOfflineTask(t.id, undefined, owner)
  }
  await refreshOfflineQueue()
}

async function mutate(command, body) {
  await api.commandOnsite(site.value.onsiteRef, command, { ...body, expectedVersion: site.value.version })
  await refreshDetails()
  notice.value = '现场操作已送达并追加记录。'
}

async function download(fact, fileRef) {
  const blob = await api.downloadOnsiteFile(site.value.onsiteRef, fact.factRef, fileRef)
  const url = URL.createObjectURL(blob), anchor = document.createElement('a')
  anchor.href = url; anchor.download = fileRef; anchor.click(); URL.revokeObjectURL(url)
}

async function lookupApplication() {
  try { application.value = await getApplication(allocation.applicationRef) }
  catch (e) { application.value = null; error.value = e }
}

async function allocate() {
  const candidate = candidates.value.find(c => c.applicationRef === allocation.applicationRef)
  const expectedVersion = candidate?.expectedVersion ?? page.value.records.find(row => row.applicationRef === allocation.applicationRef)?.version ?? 0
  const value = await api.allocateBooth(allocation.applicationRef, {
    expectedVersion,
    boothRef: allocation.boothRef,
    reasonSummary: allocation.reasonSummary || '核验决定后分配本场摊位',
  })
  navigate(`/onsite-participations/${value.onsiteRef}`)
}

async function reallocate() {
  await api.allocateBooth(site.value.applicationRef, { expectedVersion: site.value.version, boothRef: allocation.boothRef, reasonSummary: reason.value })
  await refreshDetails()
  notice.value = '重新分配已追加，并已向商户发送最新摊位号通知。'
}

async function savePolicy() {
  policy.value = await api.setDeadlinePolicy(marketRef.value, {
    expectedVersion: policy.value?.version ?? 0,
    deadlineLimitAt: utc(policyForm.deadlineLimitAt),
    reasonSummary: policyForm.reasonSummary,
  })
  notice.value = '本场整改期限边界已由管理员记录。'
}

async function triggerEntryReminders() {
  const res = await api.sendEntryReminders(marketRef.value, { note: entryReminderNote.value || null })
  entryReminderNote.value = ''
  notice.value = `活动前入场提醒已发出：触达 ${res.sentCount} 位已分摊位待入场商户（跳过 ${res.skippedCount} 位），请在“我的通知 → 触达失败跟进”核查邮件送达情况。`
}

async function triggerDueReminder(rectRef) {
  const res = await api.sendDueReminder(rectRef, {})
  notice.value = `整改临期催办提醒已发出（${res.overdue ? '已逾期' : `剩余约 ${Math.max(1, res.remainingMinutes)} 分钟`}）。`
}

async function handleOnline() {
  isOnline.value = true
  await refreshOfflineQueue()
  if (currentAccountRef.value && pendingOfflineCount.value > 0) {
    await flushQueueNow()
  }
}
function handleOffline() {
  isOnline.value = false
}

onMounted(() => {
  window.addEventListener('online', handleOnline)
  window.addEventListener('offline', handleOffline)
  run(initialize)
})
onBeforeUnmount(() => {
  stopCameraScan()
  window.removeEventListener('online', handleOnline)
  window.removeEventListener('offline', handleOffline)
})
</script>

<template>
  <div class="onsite-mobile-root">
    <div class="page-heading compact-heading">
      <div>
        <h1>{{ merchant ? '我的现场履约与整改' : '移动端现场工作台' }}</h1>
        <p>{{ merchant ? '查看摊位号、入场定位码与现场整改倒计时，支持多图拍照回传与弱网暂存补发。' : '选市集 → 搜摊位／扫码定位 → 多图巡查 → 相对时限整改 → 一键复查关闭。' }}</p>
      </div>
      <button class="button secondary" :disabled="busy" @click="run(initialize)">刷新状态</button>
    </div>

    <!-- 网络与离线兜底状态条 -->
    <div class="status-strip" :class="{ offline: !isOnline || usingOfflineRoster }">
      <span class="status-dot" :class="{ off: !isOnline }"></span>
      <span>{{ isOnline ? '在线实时核验' : '离线／弱网模式（待发送证据将本地暂存）' }}</span>
      <span v-if="lastSyncedAt" class="muted">· 最近核对：{{ formatDate(lastSyncedAt) }}</span>
      <button
        v-if="pendingOfflineCount > 0"
        class="button teal small"
        type="button"
        :disabled="flushingOffline || !isOnline"
        @click="flushQueueNow"
      >{{ flushingOffline ? '正在补发…' : `立即补发离线队列（${pendingOfflineCount}）` }}</button>
    </div>

    <p v-if="error" class="error-banner" role="alert">{{ errorText(error) }}</p>
    <p v-if="notice" class="info-banner" role="status">{{ notice }}</p>
    <p v-if="foreignOfflineSummary.total > 0" class="info-banner" role="status" data-testid="foreign-offline-notice">
      本设备存在 {{ foreignOfflineSummary.total }} 条属于其他账号或未绑定归属的旧版待发送离线任务，已按原账号隔离保护，禁止由当前账号查看详情或自动代发；请切回原录入账号处理。
    </p>

    <!-- 离线暂存队列面板（弱网兜底清晰区分待发送与已送达） -->
    <section v-if="offlineTasks.length" class="card offline-queue-card" data-testid="offline-queue-panel">
      <div class="card-header">
        <div>
          <h3>证据与任务离线队列</h3>
          <p>明确区分“待发送（离线暂存）”与“已送达服务端”；联网恢复后自动按原幂等键补发，防止丢图或重复提交。</p>
        </div>
        <div class="inline-actions">
          <button v-if="pendingOfflineCount > 0" class="button teal small" type="button" :disabled="flushingOffline || !isOnline" @click="flushQueueNow">
            {{ flushingOffline ? '补发中…' : '立即补发' }}
          </button>
          <button v-if="offlineTasks.some(t => t.status === 'DELIVERED')" class="button secondary small" type="button" @click="clearDeliveredOffline">清除已送达</button>
        </div>
      </div>
      <div v-for="task in offlineTasks" :key="task.id" class="queue-item">
        <div class="queue-item-head">
          <strong>{{ task.title }}</strong>
          <span class="badge" :class="{ warning: task.status === 'PENDING_OFFLINE' || task.status === 'SENDING', danger: task.status === 'FAILED' }">
            {{ queueStatusLabel(task.status) }}
          </span>
        </div>
        <p class="muted" style="margin: 4px 0;">
          照片附件 {{ task.files.length }} 份
          <span v-if="task.serverRef"> · 服务端编号：<code>{{ task.serverRef }}</code></span>
          <span v-if="task.deliveredAt"> · 送达时间：{{ formatDate(task.deliveredAt) }}</span>
        </p>
        <div v-if="task.files.length" class="file-chip-list">
          <span v-for="f in task.files" :key="f.localId" class="file-chip">
            {{ f.name }} · <em>{{ fileStatusLabel(f.status) }}</em>
          </span>
        </div>
        <p v-if="task.lastError" class="error-text">{{ task.lastError }}</p>
      </div>
    </section>

    <!-- 一、列表与定位工作台 -->
    <template v-if="!route.onsiteRef">
      <MerchantOnboardingGuide
        v-if="merchant && onboardingLoaded && !merchantOnboardingReady"
        :status="onboardingStatus"
        current-page="/onsite-participations"
        compact
      />

      <!-- 市集选择器：不再强制手填 36 位 mkt_ -->
      <section v-if="host" class="card">
        <div class="card-header">
          <div>
            <h2>选择现场市集</h2>
            <p>自动列出您有现场权限的市集，点击卡片立即进入，无需记忆 36 位市集编号。</p>
          </div>
          <button class="button secondary small" type="button" @click="showManualMarketInput = !showManualMarketInput">
            {{ showManualMarketInput ? '收起手工输入' : '按编号直达' }}
          </button>
        </div>
        <div v-if="accessibleMarkets.length" class="market-chip-grid">
          <button
            v-for="m in accessibleMarkets"
            :key="m.marketRef"
            type="button"
            class="market-pill"
            :class="{ selected: marketRef === m.marketRef }"
            @click="switchMarket(m.marketRef)"
          >
            <strong>{{ m.displayName }}</strong>
            <small>{{ m.venueSummary || '现场待确认地点' }}</small>
            <span class="pill-metrics">已分摊位 {{ m.participationCount }} · 已签到 {{ m.checkedInCount }} · 未闭环整改 {{ m.openRectificationCount }}</span>
          </button>
        </div>
        <p v-else class="empty-state">当前账号尚未获授任何市集的现场权限，请联系主办方管理员授权。</p>

        <form v-if="showManualMarketInput" class="form-grid" style="margin-top: 12px;" @submit.prevent="switchMarket(marketRef)">
          <div class="field">
            <label for="onsite-market">本场市集引用（备用）</label>
            <input id="onsite-market" v-model.trim="marketRef" required pattern="mkt_[0-9a-f]{32}" placeholder="mkt_..." />
          </div>
          <button class="button secondary" :disabled="busy">进入本场</button>
        </form>
      </section>

      <!-- 定位商户栏（名单搜索 + 状态分组 + 扫码定位） -->
      <section v-if="enabledHost" class="card">
        <div class="card-header">
          <div>
            <h2>现场商户快速定位</h2>
            <p>按摊位号、商户名即时检索，或使用扫码定位；二维码仅用于找到商户，不取代到场与资格实时核对。</p>
          </div>
          <button class="button teal small" type="button" @click="scanOpen = !scanOpen">
            {{ scanOpen ? '关闭扫码定位' : '扫码／输码定位' }}
          </button>
        </div>

        <form class="search-row" @submit.prevent="run(() => loadList(1))">
          <input
            v-model.trim="filterKeyword"
            type="search"
            class="search-input"
            aria-label="按摊位号或商户名搜索"
            placeholder="搜摊位号（如 A01）或商户名…"
          />
          <button class="button teal" type="submit" :disabled="busy">查找</button>
          <button v-if="filterKeyword" class="button secondary" type="button" @click="filterKeyword = ''; run(() => loadList(1))">清空</button>
        </form>

        <div class="stage-tabs" role="tablist">
          <button
            v-for="tab in STAGE_TABS"
            :key="tab.code"
            type="button"
            class="stage-tab"
            :class="{ active: filterStage === tab.code }"
            @click="selectStage(tab.code)"
          >{{ tab.label }}</button>
        </div>

        <!-- 扫码／输码定位抽屉 -->
        <div v-if="scanOpen" class="scan-box">
          <p class="muted" style="margin-bottom: 10px;">扫码或输入摊位号／入场码（<code>ONS:ons_...</code>）可秒级定位该摊位记录；实际放行仍由服务端实时核验当前资格与到场状态。</p>
          <div class="search-row">
            <input v-model.trim="scanCodeInput" class="search-input" placeholder="粘贴扫码结果 ONS:ons_... 或输入摊位号 B01" />
            <button class="button teal small" type="button" :disabled="busy || !scanCodeInput" @click="run(doLookup)">立即定位</button>
            <button v-if="!cameraActive" class="button secondary small" type="button" @click="startCameraScan">打开摄像头扫码</button>
            <button v-else class="button danger small" type="button" @click="stopCameraScan">停止摄像头</button>
          </div>
          <video v-if="cameraActive" ref="videoEl" class="scan-video" playsinline muted></video>
          <p v-if="scanFeedback" class="error-text">{{ scanFeedback }}</p>
          <div v-if="scanResult?.matched && scanResult.participation" class="scan-hit-card">
            <strong>已定位：{{ scanResult.participation.currentAllocation?.boothCode || '未分摊位' }} · {{ scanResult.participation.merchantName }}</strong>
            <p class="muted">{{ scanResult.notice }}</p>
            <p>签到：{{ label(scanResult.participation.attendanceStatus) }} · 资格：{{ scanResult.participation.qualificationBlocked ? '受阻待核对' : '当前有效' }}</p>
            <a class="button teal small" :href="`#/onsite-participations/${scanResult.participation.onsiteRef}`">进入该摊位作业台</a>
          </div>
        </div>

        <!-- 活动前入场提醒快捷触发 -->
        <div v-if="!ended" class="reminder-bar">
          <input v-model.trim="entryReminderNote" class="search-input" placeholder="可选补充入场提示（如：东门卸货通道 08:30 开放）" />
          <button class="button secondary small" type="button" :disabled="busy" @click="run(triggerEntryReminders)">发送活动前入场提醒</button>
        </div>
      </section>

      <!-- 商户／摊位任务卡片列表 -->
      <section v-if="!merchant || merchantOnboardingReady || page.records.length" class="card">
        <div class="card-header">
          <div>
            <h2>{{ merchant ? '我的现场摊位与整改任务' : '本场商户现场列表' }}</h2>
            <p v-if="usingOfflineRoster">离线缓存快照（{{ formatDate(lastSyncedAt) }}）</p>
          </div>
          <span class="badge">{{ page.total }} 家</span>
        </div>
        <p v-if="!page.records.length" class="empty-state">暂无匹配的现场参与记录。</p>
        <div class="booth-card-list">
          <div v-for="row in page.records" :key="row.onsiteRef" class="booth-card">
            <div class="booth-card-top">
              <div>
                <span class="booth-code-tag">{{ row.currentAllocation?.boothCode || '待分摊' }}</span>
                <strong class="merchant-title">{{ row.merchantName || row.merchantRef }}</strong>
              </div>
              <span class="badge" :class="{ warning: !row.attended || row.openRectificationCount > 0, danger: row.qualificationBlocked }">
                {{ row.openRectificationCount > 0 ? `整改中（${row.openRectificationCount}）` : label(row.attendanceStatus) }}
              </span>
            </div>
            <p class="muted" style="margin: 6px 0;">
              {{ row.marketDisplayName ? `${row.marketDisplayName} · ` : '' }}
              {{ row.currentAllocation?.boothLabel || '尚未分配具体摊位' }} · {{ label(row.allocationStatus) }}
            </p>
            <p v-if="row.nearestRectificationDueAt" class="countdown-pill" :class="{ overdue: countdownOf(row.nearestRectificationDueAt).overdue }">
              整改倒计时：{{ countdownOf(row.nearestRectificationDueAt).text }}
              <span v-if="row.pendingRecheckCount > 0"> · 已有 {{ row.pendingRecheckCount }} 项待复查</span>
            </p>
            <div class="inline-actions" style="margin-top: 8px;">
              <a class="button teal small" :href="`#/onsite-participations/${row.onsiteRef}`">
                {{ merchant ? '进入查看／回传整改' : '进入现场作业' }}
              </a>
              <small class="code-value">{{ row.checkinCode || row.onsiteRef }}</small>
            </div>
          </div>
        </div>
        <PageControls :page="page" :loading="busy" @change="n => run(() => loadList(n))" />
      </section>

      <!-- 摊位与分配（下拉选已获准商户，不再强制手填 36 位 app_） -->
      <template v-if="enabledHost && !usingOfflineRoster">
        <BatchPublicationPanel v-if="admin && marketRef" :market-ref="marketRef" />

        <section class="card">
          <div class="card-header">
            <div>
              <h2>摊位管理与分配</h2>
              <p>从已获准参加的商户名单中直接选择并分配摊位，无需手输 36 位申请编号。</p>
            </div>
            <button class="button secondary small" type="button" @click="showManualAppInput = !showManualAppInput">
              {{ showManualAppInput ? '使用候选下拉' : '手工填申请编号' }}
            </button>
          </div>
          <form v-if="admin" class="form-grid" style="margin-bottom: 16px;" @submit.prevent="run(async () => { await api.createBooth(marketRef, booth); await loadBooths(); booth.code = ''; booth.label = '' })">
            <div class="field"><label for="booth-code">新建摊位编号</label><input id="booth-code" v-model.trim="booth.code" required maxlength="64" placeholder="如 B01" /></div>
            <div class="field"><label for="booth-label">摊位名称</label><input id="booth-label" v-model.trim="booth.label" required maxlength="200" placeholder="如 B01 桂花饮品摊" /></div>
            <button class="button secondary" :disabled="busy || ended">建立摊位</button>
          </form>

          <form class="stack-form" @submit.prevent="run(allocate)">
            <div v-if="!showManualAppInput" class="field">
              <label for="allocation-candidate">选择已获准参加且待分摊位的商户（{{ candidates.length }} 位）</label>
              <select id="allocation-candidate" v-model="allocation.applicationRef" required>
                <option value="">请选择已获准商户</option>
                <option v-for="c in candidates" :key="c.applicationRef" :value="c.applicationRef">
                  {{ c.merchantName }}（{{ c.merchantTypeCode === 'FOOD_STALL' ? '食品摊贩' : '固定商户' }}）
                </option>
              </select>
            </div>
            <template v-else>
              <div class="field"><label for="allocation-app">已允许参加的申请引用（备用）</label><input id="allocation-app" v-model.trim="allocation.applicationRef" required pattern="app_[0-9a-f]{32}" @input="application = null" /></div>
              <button class="button secondary small" type="button" :disabled="busy || !allocation.applicationRef" @click="run(lookupApplication)">核查申请决定</button>
              <p v-if="application">{{ application.statusCode }} · {{ application.decisions[0]?.conclusionCode || '尚无决定' }} · {{ application.decisions[0]?.effectStatusCode }}</p>
            </template>
            <div class="field">
              <label for="allocation-booth">选择摊位</label>
              <select id="allocation-booth" v-model="allocation.boothRef" required>
                <option value="">请选择摊位</option>
                <option v-for="b in booths.records" :key="b.boothRef" :value="b.boothRef">{{ b.code }} · {{ b.label }}</option>
              </select>
            </div>
            <div class="field">
              <label for="allocation-reason">分配说明</label>
              <input id="allocation-reason" v-model.trim="allocation.reasonSummary" required maxlength="1000" />
            </div>
            <button class="button teal" :disabled="busy || ended || (application && !canAllocate(application, role))">核验决定并分配摊位</button>
          </form>
        </section>

        <!-- 管理员可选整改期限边界（不再阻断整改发起） -->
        <section class="card">
          <div class="card-header">
            <div>
              <h3>本场整改期限上限（可选配置）</h3>
              <p>{{ policy ? `管理员已设最晚处理边界：${formatDate(policy.deadlineLimitAt)}` : '未设置全局上限时，工作人员也可按快捷相对时限直接下达整改（默认不超过活动闭市时间）。' }}</p>
            </div>
            <button v-if="admin" class="button secondary small" type="button" @click="showAdvancedPolicy = !showAdvancedPolicy">
              {{ showAdvancedPolicy ? '收起设置' : '设置管理员上限' }}
            </button>
          </div>
          <form v-if="admin && showAdvancedPolicy" class="form-grid" @submit.prevent="run(savePolicy)">
            <div class="field"><label for="policy-limit">最晚处理时间</label><input id="policy-limit" v-model="policyForm.deadlineLimitAt" type="datetime-local" required /></div>
            <div class="field"><label for="policy-reason">设置原因</label><input id="policy-reason" v-model.trim="policyForm.reasonSummary" required maxlength="1000" /></div>
            <button class="button secondary" :disabled="busy">记录上限边界</button>
          </form>
        </section>
      </template>
    </template>

    <!-- 二、单摊位移动端现场作业台 -->
    <template v-if="site">
      <section class="card site-hero">
        <div class="booth-card-top">
          <div>
            <span class="booth-code-tag">{{ site.currentAllocation?.boothCode || '未分摊' }}</span>
            <h2 style="margin: 4px 0 2px;">{{ site.merchantName || site.merchantRef }}</h2>
            <p class="muted" style="margin: 0;">{{ site.marketDisplayName || site.marketRef }} · {{ site.currentAllocation?.boothLabel || '暂无当前摊位' }}</p>
          </div>
          <a v-if="host" class="button secondary small" :href="`#/markets/${site.marketRef}/onsite`">返回名单</a>
          <a v-else class="button secondary small" href="#/onsite-participations">返回我的摊位</a>
        </div>
        <div class="status-badges">
          <span class="badge">{{ label(site.allocationStatus) }}</span>
          <span class="badge" :class="{ warning: !site.attended }">{{ label(site.attendanceStatus) }}</span>
          <span class="badge" :class="{ danger: site.qualificationBlocked }">{{ site.qualificationBlocked ? `资格待处理：${site.basisReason}` : '当前资格有效' }}</span>
          <span v-if="site.openRectificationCount > 0" class="badge warning">未关闭整改：{{ site.openRectificationCount }}</span>
        </div>
        <p v-if="site.qualificationBlocked" class="error-banner">资格或决定依据发生变化（{{ site.basisReason }}）。未执行动作已暂停；已签到的客观巡查与整改记录仍保留。</p>
        <p v-if="ended" class="info-banner">活动已结束，现场执行只读；未关闭整改仍可继续追加提交与人工复查。</p>

        <!-- 入场定位码卡片（明确声明不取代到场与资格核对） -->
        <div class="qr-card">
          <div class="qr-svg" v-html="checkinQrSvg"></div>
          <div>
            <strong>摊位入场定位码</strong>
            <p class="code-value" style="margin: 4px 0;">{{ site.checkinCode }}</p>
            <p class="muted" style="margin: 0; font-size: 12px;">仅供工作人员扫码或输码快速定位本摊位记录，不取代到场确认与服务端当前资格实时核对。</p>
          </div>
        </div>
      </section>

      <!-- 现场签到（仅未签到且有权时优先展示） -->
      <section v-if="enabledHost && (!site.attended || canConfirmAttendance(site, role, authorized))" class="card">
        <h2>1. 现场签到与到场核对</h2>
        <p class="muted">不使用定位、人脸识别或闸机；弱网离线记录仅提交为“离线到场事实待核对”，未确认前不放行经营。</p>
        <form v-if="!site.attended" class="stack-form" @submit.prevent="run(submitAttendance)">
          <div class="form-grid">
            <div class="field">
              <label for="attend-kind">到场类型</label>
              <select id="attend-kind" v-model="attendance.kindCode">
                <option value="NORMAL">现场正常签到（实时核验资格）</option>
                <option value="OFFLINE_PENDING">离线名单到场，待核对</option>
                <option value="LATE_PENDING">迟到，待人工判断</option>
                <option value="MANUAL_MISSING">人工补记（须管理员确认）</option>
                <option value="NO_SHOW">未到场</option>
              </select>
            </div>
            <div class="field">
              <label for="attend-at">到场时间</label>
              <input id="attend-at" v-model="attendance.occurredAt" type="datetime-local" required />
            </div>
          </div>
          <div class="field">
            <label for="attend-basis">核对依据</label>
            <input id="attend-basis" v-model.trim="attendance.basisSummary" required maxlength="1000" />
          </div>
          <button class="button teal" :disabled="busy || (!isOnline ? false : !canAttend(site, role, authorized, attendance.kindCode))">
            {{ isOnline ? '确认记录到场' : '离线暂存待核到场事实' }}
          </button>
        </form>

        <form v-if="canConfirmAttendance(site, role, authorized)" class="form-grid" style="margin-top: 16px;" @submit.prevent="run(() => mutate('attendance-confirmations', confirmation))">
          <div class="field">
            <label for="attend-confirm">待核到场人工结论</label>
            <select id="attend-confirm" v-model="confirmation.conclusionCode">
              <option value="CONFIRM" :disabled="site.qualificationBlocked">确认到场（重检资格并放行）</option>
              <option value="EXCEPTION">标记异常，继续处理</option>
            </select>
          </div>
          <div class="field">
            <label for="attend-confirm-reason">确认说明</label>
            <input id="attend-confirm-reason" v-model.trim="confirmation.reasonSummary" required maxlength="1000" />
          </div>
          <button class="button teal" :disabled="busy">提交人工核对</button>
        </form>
      </section>

      <!-- 2. 拍照多图直传巡查 + 异常直转整改 -->
      <section class="card">
        <h2>{{ host ? '2. 现场拍照巡查' : '现场巡查记录' }}</h2>
        <form v-if="canInspect(site, role, authorized)" class="stack-form" @submit.prevent="run(submitInspection)">
          <div class="form-grid">
            <div class="field">
              <label for="inspect-outcome">巡查结果</label>
              <select id="inspect-outcome" v-model="inspection.outcomeCode">
                <option value="ABNORMAL">发现异常（可立即下达整改）</option>
                <option value="NORMAL">巡查正常</option>
              </select>
            </div>
            <div class="field">
              <label for="inspect-at">巡查时间</label>
              <input id="inspect-at" v-model="inspection.occurredAt" type="datetime-local" required />
            </div>
          </div>

          <div class="quick-chip-row">
            <span class="muted" style="font-size: 12px;">快捷描述：</span>
            <button v-for="tpl in QUICK_INSPECTION_TEMPLATES" :key="tpl" type="button" class="chip-btn" @click="inspection.factsSummary = tpl">
              {{ tpl.slice(0, 14) }}…
            </button>
          </div>

          <div class="field">
            <label for="inspect-facts">客观巡查事实</label>
            <textarea id="inspect-facts" v-model.trim="inspection.factsSummary" required maxlength="2000" placeholder="记录现场看到的客观事实，可点上方快捷描述带入后微调"></textarea>
          </div>

          <div class="field">
            <label for="inspect-file">拍照／多图直传（支持一次连选多张 PNG/JPEG/PDF，最多 10 份）</label>
            <input
              id="inspect-file"
              type="file"
              multiple
              capture="environment"
              accept="image/png,image/jpeg,application/pdf"
              :disabled="busy"
              @change="e => uploadMultiple(e, inspection)"
            />
          </div>
          <div v-if="inspection.files.length" class="file-chip-list">
            <div v-for="file in inspection.files" :key="file.localId" class="file-chip">
              <span>{{ file.name }}</span>
              <span class="badge small-badge" :class="{ warning: file.status !== 'UPLOADED', danger: file.status === 'FAILED' }">{{ fileStatusLabel(file.status) }}</span>
              <button type="button" class="chip-remove" @click="inspection.files = inspection.files.filter(f => f.localId !== file.localId)">×</button>
            </div>
          </div>
          <button class="button teal" :disabled="busy">
            {{ !isOnline || inspection.files.some(f => !f.fileRef) ? '离线保存巡查与照片（待发送）' : '提交巡查记录' }}
          </button>
        </form>
        <p v-else-if="host && !site.attended" class="info-banner">完成到场确认后即可拍照巡查。</p>

        <div v-for="row in inspections.records" :key="row.inspectionRef" class="sub-card">
          <div class="booth-card-top">
            <strong>{{ label(row.outcomeCode) }} · {{ formatDate(row.occurredAt) }}</strong>
            <button
              v-if="enabledHost && row.outcomeCode === 'ABNORMAL' && !ended"
              class="button teal small"
              type="button"
              :disabled="busy"
              @click="rectify.inspectionRef = row.inspectionRef; rectify.requirementSummary = row.factsSummary"
            >基于此异常下达整改</button>
          </div>
          <p style="margin: 6px 0;">{{ row.factsSummary }}</p>
          <small class="code-value">{{ row.inspectionRef }}</small>
        </div>
        <PageControls :page="inspections" :loading="busy" @change="n => run(() => loadInspections(n))" />
      </section>

      <!-- 3. 下达整改（免全局前置 policy，支持快捷相对时限） -->
      <section v-if="enabledHost && rectify.inspectionRef && !ended" class="card highlight-card" data-testid="rectify-form-card">
        <h2>3. 下达现场整改（快捷相对时限）</h2>
        <p class="muted">不依赖全局前置期限配置；快捷相对时限仅作参考示例，具体截止时刻由责任人结合问题性质确认或调整，不统一延后。</p>
        <form class="stack-form" @submit.prevent="run(issueRectification)">
          <div class="field">
            <label for="rectify-requirement">整改要求</label>
            <textarea id="rectify-requirement" v-model.trim="rectify.requirementSummary" required maxlength="2000"></textarea>
          </div>
          <label class="checkbox-row"><input v-model="rectify.evidenceRequired" type="checkbox" /> 必须上传整改后照片证据（缺证据不可关闭）</label>

          <div class="field">
            <label>快捷相对时限（点击后确认下方具体时间）</label>
            <div class="preset-grid">
              <button
                v-for="preset in RELATIVE_DEADLINE_PRESETS"
                :key="preset.code"
                type="button"
                class="preset-btn"
                :class="{ active: rectify.relativePresetCode === preset.code }"
                @click="pickRelativePreset(preset.code)"
              >{{ preset.label }}</button>
            </div>
            <p v-if="rectify.boundaryHint" class="muted" style="font-size: 12px; margin: 4px 0 0;">{{ rectify.boundaryHint }}</p>
          </div>

          <div class="field">
            <label for="rectify-due">责任人确认的整改截止时间（{{ policy ? `管理员上限 ${formatDate(policy.deadlineLimitAt)}` : (marketPlannedEndAt ? `不晚于闭市 ${formatDate(marketPlannedEndAt)}` : '责任人自定') }}）</label>
            <input id="rectify-due" v-model="rectify.dueAt" type="datetime-local" required />
          </div>
          <div class="inline-actions">
            <button class="button teal" :disabled="busy">{{ isOnline ? '下达整改并通知商户' : '离线暂存整改（待发送）' }}</button>
            <button class="button secondary" type="button" @click="rectify.inspectionRef = ''">取消</button>
          </div>
        </form>
      </section>

      <!-- 4. 整改与一键复查关闭 / 商户多图回传 -->
      <section class="card">
        <h2>{{ host ? '4. 整改追踪与一键复查关闭' : '我的现场整改任务' }}</h2>
        <p v-if="!cases.records.length" class="empty-state">当前暂无整改事项。</p>
        <div v-for="row in cases.records" :key="row.rectificationRef" class="sub-card" :class="{ 'active-case': item?.rectificationRef === row.rectificationRef }">
          <div class="booth-card-top">
            <strong>{{ label(row.stateCode) }}</strong>
            <span v-if="row.stateCode !== 'CLOSED'" class="countdown-pill" :class="{ overdue: countdownOf(row.dueAt).overdue }">
              {{ countdownOf(row.dueAt).text }}
            </span>
          </div>
          <p style="margin: 6px 0;">{{ row.requirementSummary }}</p>
          <p class="muted" style="font-size: 12px; margin: 0 0 8px;">截止：{{ formatDate(row.dueAt) }} · {{ row.evidenceRequired ? '须照片证据' : '说明即可' }}</p>
          <div class="inline-actions">
            <button class="button secondary small" :disabled="busy" @click="run(async () => selectCase(await api.getRectification(row.rectificationRef)))">
              {{ item?.rectificationRef === row.rectificationRef ? '正在处理' : '展开处理' }}
            </button>
            <button v-if="enabledHost && row.stateCode !== 'CLOSED'" class="button secondary small" type="button" :disabled="busy" @click="run(() => triggerDueReminder(row.rectificationRef))">
              发送临期催办
            </button>
          </div>
        </div>
        <PageControls :page="cases" :loading="busy" @change="n => run(() => loadCases(n))" />
      </section>

      <!-- 选中整改的处理操作台 -->
      <section v-if="item" class="card highlight-card" data-testid="rectification-detail-card">
        <div class="booth-card-top">
          <div>
            <h2>整改办理 · {{ label(item.stateCode) }}</h2>
            <p class="code-value" style="margin: 0;">{{ item.rectificationRef }} · 版本 {{ item.version }}</p>
          </div>
          <span v-if="item.stateCode !== 'CLOSED'" class="countdown-pill" :class="{ overdue: countdownOf(item.dueAt).overdue }">
            {{ countdownOf(item.dueAt).text }}
          </span>
        </div>
        <p style="margin: 10px 0;">{{ item.requirementSummary }}</p>
        <p class="muted">截止时间：{{ formatDate(item.dueAt) }} · {{ item.evidenceRequired ? '须上传整改证据照片' : '说明即可，人工复查' }}</p>
        <p v-if="item.stateCode === 'WAITING_RECHECK' && !item.evidenceComplete" class="info-banner">商户已交说明，但必要整改照片尚缺，维持等待主办方复查，不可关闭。</p>

        <!-- 商户手机端多图拍照回传 -->
        <form v-if="canSubmitRectification(item, role)" class="stack-form" @submit.prevent="run(submitEvidence)">
          <div class="field">
            <label for="rectification-explanation">整改完成说明</label>
            <textarea id="rectification-explanation" v-model.trim="submission.explanation" required maxlength="2000" placeholder="简述已完成的具体整改措施"></textarea>
          </div>
          <div class="field">
            <label for="rectification-file">拍照／多图回传整改证据（支持一次连选多张，弱网自动本地暂存）</label>
            <input
              id="rectification-file"
              type="file"
              multiple
              capture="environment"
              accept="image/png,image/jpeg,application/pdf"
              :disabled="busy"
              @change="e => uploadMultiple(e, submission)"
            />
          </div>
          <div v-if="submission.files.length" class="file-chip-list">
            <div v-for="file in submission.files" :key="file.localId" class="file-chip">
              <span>{{ file.name }}</span>
              <span class="badge small-badge" :class="{ warning: file.status !== 'UPLOADED', danger: file.status === 'FAILED' }">{{ fileStatusLabel(file.status) }}</span>
              <button type="button" class="chip-remove" @click="submission.files = submission.files.filter(f => f.localId !== file.localId)">×</button>
            </div>
          </div>
          <button class="button teal" :disabled="busy">
            {{ !isOnline || submission.files.some(f => !f.fileRef) ? '离线保存整改证据（待发送）' : '提交整改说明与照片' }}
          </button>
        </form>

        <!-- 工作人员现场复查一键关闭 / 退回继续整改 -->
        <div v-if="canReviewRectification(item, role, authorized)" class="review-box">
          <h3>现场人工复查</h3>
          <div class="field" style="margin-bottom: 12px;">
            <label for="rectification-review-reason">复查依据与核验意见（已预填常用通过结论，可直接微调）</label>
            <textarea id="rectification-review-reason" v-model.trim="review.reasonSummary" required maxlength="1000"></textarea>
          </div>
          <div class="inline-actions">
            <button
              class="button teal"
              type="button"
              data-testid="quick-close-rectification-btn"
              :disabled="busy || !canCloseRectification(item, role, authorized)"
              @click="run(quickCloseRectification)"
            >复查通过并一键关闭</button>
            <button
              class="button secondary"
              type="button"
              :disabled="busy || !review.reasonSummary"
              @click="run(() => caseCommand('reviews', { conclusionCode: 'CONTINUE_RECTIFICATION', reasonSummary: review.reasonSummary }))"
            >{{ item.evidenceComplete ? '复查不通过，继续整改' : '记录缺证据复查，继续等待' }}</button>
          </div>
        </div>

        <!-- 调整期限 -->
        <form v-if="enabledHost && item.stateCode !== 'CLOSED'" class="form-grid" style="margin-top: 16px;" @submit.prevent="run(() => caseCommand('deadline-updates', { dueAt: utc(deadline.dueAt), reasonSummary: deadline.reasonSummary }))">
          <div class="field"><label for="deadline-new">人工调整截止时间</label><input id="deadline-new" v-model="deadline.dueAt" type="datetime-local" required /></div>
          <div class="field"><label for="deadline-reason">改期说明</label><input id="deadline-reason" v-model.trim="deadline.reasonSummary" required maxlength="1000" /></div>
          <button class="button secondary" :disabled="busy">追加期限调整</button>
        </form>
      </section>

      <!-- 既有资格重检、摊位调整/释放、人工经营处置、公开面板与完整过程事实 -->
      <PublicationPanel v-if="admin || merchant" :site="site" />

      <details v-if="enabledHost" class="card details-panel">
        <summary>更多现场治理操作（资格重检／摊位调整释放／人工经营处置）</summary>
        <div class="stack-form" style="margin-top: 14px;">
          <form class="stack-form" @submit.prevent="run(() => mutate('eligibility-checks', { reasonSummary: reason }))">
            <div class="field"><label for="site-reason">资格重检／调整／释放理由</label><textarea id="site-reason" v-model.trim="reason" required maxlength="1000"></textarea></div>
            <div class="inline-actions">
              <button class="button secondary" :disabled="busy">同步当前资格与决定依据</button>
              <button class="button danger" type="button" :disabled="busy || !physical || !site.currentAllocation || !reason" @click="run(() => mutate('booth-releases', { reasonSummary: reason }))">记录释放摊位</button>
            </div>
          </form>
          <form v-if="physical" class="form-grid" @submit.prevent="run(() => site.currentAllocation ? mutate('booth-adjustments', { boothRef: allocation.boothRef, reasonSummary: reason }) : reallocate())">
            <div class="field"><label for="adjust-booth">选择本场摊位</label><select id="adjust-booth" v-model="allocation.boothRef" required><option value="">请选择</option><option v-for="b in booths.records" :key="b.boothRef" :value="b.boothRef">{{ b.code }} · {{ b.label }}</option></select></div>
            <button class="button secondary" :disabled="busy || !reason || site.qualificationBlocked">{{ site.currentAllocation ? '核验并追加摊位调整' : '核验决定并重新分配' }}</button>
          </form>
          <form v-if="physical && site.attended" class="form-grid" @submit.prevent="run(() => mutate('dispositions', disposition))">
            <div class="field"><label for="disposition">现场人工经营处置</label><select id="disposition" v-model="disposition.conclusionCode"><option value="PAUSE">暂停</option><option value="CANNOT_CONTINUE">不能继续</option><option value="CONTINUE">人工判断继续</option></select></div>
            <div class="field"><label for="disposition-reason">处置依据</label><input id="disposition-reason" v-model.trim="disposition.reasonSummary" required maxlength="1000" /></div>
            <button class="button secondary" :disabled="busy">追加人工处置</button>
          </form>
        </div>
      </details>

      <section class="card">
        <h2>过程事实与证据留痕</h2>
        <p class="muted">发生时间与记录时间分别保留；整改关闭绝不覆盖原始巡查异常。</p>
        <div v-for="fact in history.records" :key="fact.factRef" class="sub-card">
          <strong>{{ fact.typeCode }}</strong>
          <p class="muted" style="font-size: 12px; margin: 4px 0;">发生：{{ formatDate(fact.occurredAt) }} · 记录：{{ formatDate(fact.recordedAt) }}</p>
          <dl>
            <template v-for="(value, key) in factData(fact)" :key="key">
              <dt>{{ key }}</dt>
              <dd>{{ typeof value === 'object' ? JSON.stringify(value) : value }}</dd>
            </template>
          </dl>
          <div v-if="fact.fileRefs?.length" class="inline-actions" style="margin-top: 8px;">
            <button v-for="fileRef in fact.fileRefs" :key="fileRef" class="button secondary small" :disabled="busy" @click="run(() => download(fact, fileRef))">
              下载证据 {{ fileRef.slice(0, 12) }}…
            </button>
          </div>
        </div>
        <PageControls :page="history" :loading="busy" @change="n => run(() => loadHistory(n))" />
      </section>
    </template>
  </div>
</template>

<style scoped>
.onsite-mobile-root { max-width: 100%; }
.compact-heading { margin-bottom: 16px; }
.status-strip { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 10px 14px; margin-bottom: 14px; border: 1px solid #b8e2d5; border-radius: 10px; background: #ecfaf5; font-size: 13px; }
.status-strip.offline { border-color: #f0c8c5; background: var(--danger-soft); color: var(--danger); }
.status-dot { width: 9px; height: 9px; border-radius: 50%; background: var(--teal); flex-shrink: 0; }
.status-dot.off { background: var(--danger); }
.offline-queue-card { border-color: #e4c78d; background: #fffbf2; }
.queue-item { padding: 10px 12px; border: 1px solid var(--line); border-radius: 10px; background: var(--surface); margin-top: 10px; }
.queue-item-head { display: flex; justify-content: space-between; align-items: center; gap: 8px; flex-wrap: wrap; }
.market-chip-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 10px; }
.market-pill { display: grid; gap: 4px; text-align: left; padding: 12px; border: 1px solid var(--line-strong); border-radius: 10px; background: var(--surface); color: var(--ink); }
.market-pill.selected { border-color: var(--teal); background: var(--teal-soft); }
.pill-metrics { font-size: 12px; color: var(--navy); font-weight: 600; }
.search-row { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.search-input { flex: 1 1 180px; min-height: 44px; padding: 10px 12px; border: 1px solid var(--line-strong); border-radius: 9px; background: var(--surface); }
.stage-tabs { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 12px; }
.stage-tab { min-height: 36px; padding: 6px 12px; border: 1px solid var(--line-strong); border-radius: 999px; background: var(--surface); color: var(--navy); font-size: 13px; font-weight: 600; }
.stage-tab.active { background: var(--navy); color: white; border-color: var(--navy); }
.scan-box { margin-top: 12px; padding: 12px; border: 1px dashed var(--teal); border-radius: 10px; background: #f7fcfb; }
.scan-video { width: 100%; max-height: 220px; margin-top: 10px; border-radius: 8px; background: #000; object-fit: cover; }
.scan-hit-card { margin-top: 10px; padding: 12px; border: 1px solid #b8e2d5; border-radius: 10px; background: var(--surface); }
.reminder-bar { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; padding-top: 12px; border-top: 1px solid var(--line); }
.booth-card-list { display: grid; gap: 12px; }
.booth-card, .sub-card { padding: 14px; border: 1px solid var(--line); border-radius: 12px; background: var(--surface); margin-top: 10px; }
.sub-card.active-case { border-color: var(--teal); background: #f4fbfa; }
.booth-card-top { display: flex; justify-content: space-between; align-items: flex-start; gap: 10px; flex-wrap: wrap; }
.booth-code-tag { display: inline-block; padding: 3px 9px; margin-right: 8px; border-radius: 6px; background: var(--navy); color: white; font-weight: 800; font-size: 12px; }
.merchant-title { font-size: 16px; color: var(--navy); }
.countdown-pill { display: inline-flex; align-items: center; padding: 4px 10px; border-radius: 999px; background: var(--amber-soft); color: var(--amber); font-size: 12px; font-weight: 700; margin: 4px 0; }
.countdown-pill.overdue { background: var(--danger-soft); color: var(--danger); }
.status-badges { display: flex; flex-wrap: wrap; gap: 6px; margin: 12px 0; }
.qr-card { display: flex; align-items: center; gap: 14px; padding: 12px; border: 1px solid var(--line); border-radius: 10px; background: var(--paper); margin-top: 12px; flex-wrap: wrap; }
.qr-svg :deep(svg) { width: 88px; height: 88px; display: block; border-radius: 6px; border: 1px solid var(--line); }
.preset-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.preset-btn { min-height: 44px; padding: 8px 10px; border: 1px solid var(--line-strong); border-radius: 9px; background: var(--surface); color: var(--navy); font-weight: 700; }
.preset-btn.active { border-color: var(--teal); background: var(--teal); color: white; }
.quick-chip-row { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; }
.chip-btn { padding: 5px 10px; border: 1px solid var(--line-strong); border-radius: 999px; background: var(--paper); font-size: 12px; color: var(--navy); }
.file-chip-list { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 6px; }
.file-chip { display: inline-flex; align-items: center; gap: 6px; padding: 5px 10px; border: 1px solid var(--line-strong); border-radius: 999px; background: var(--paper); font-size: 12px; }
.chip-remove { border: none; background: transparent; color: var(--danger); font-weight: 800; padding: 0 4px; }
.highlight-card { border-color: var(--teal); box-shadow: 0 6px 20px rgba(11, 125, 120, 0.08); }
.checkbox-row { display: flex; align-items: center; gap: 8px; font-size: 13px; color: var(--navy); font-weight: 600; }
.review-box { margin-top: 14px; padding-top: 14px; border-top: 1px solid var(--line); }
.details-panel summary { cursor: pointer; font-weight: 700; color: var(--navy); }
.error-text { color: var(--danger); font-size: 12px; margin: 6px 0 0; }
.small-badge { min-height: 20px; padding: 2px 7px; font-size: 11px; }
dl { display: grid; grid-template-columns: minmax(100px, 1fr) minmax(0, 3fr); gap: 6px 10px; font-size: 13px; margin: 6px 0 0; }
dt { color: var(--muted); } dd { margin: 0; white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
