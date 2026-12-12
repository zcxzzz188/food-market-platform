export const onsiteLabels = {
  UNASSIGNED: '未分配', ASSIGNED: '已分配', NEEDS_ADJUSTMENT: '需要调整', PAUSED_QUALIFICATION: '资格变化，暂停执行', RELEASED: '已释放', ENDED_READ_ONLY: '活动结束，只读',
  NOT_CHECKED: '尚未签到', CHECKED_IN: '已签到', MANUAL_PENDING: '待管理员核对补记', MANUAL_CONFIRMED: '补记已确认', OFFLINE_PENDING: '离线到场事实待核对', LATE_PENDING: '迟到待人工判断', EXCEPTION: '签到异常待处理', NO_SHOW: '未到场',
  UNDETERMINED: '尚未人工处置', CONTINUE: '人工确认继续', PAUSE: '人工决定暂停', CANNOT_CONTINUE: '人工决定不能继续',
  NORMAL: '巡查正常', ABNORMAL: '发现异常', WAITING_MERCHANT: '等待商户提交', WAITING_RECHECK: '等待主办方复查', CONTINUE_RECTIFICATION: '继续整改', CLOSED: '复查通过并关闭',
}

export const RELATIVE_DEADLINE_PRESETS = [
  { code: '30M', label: '30 分钟内', minutes: 30 },
  { code: '1H', label: '1 小时内', minutes: 60 },
  { code: '2H', label: '2 小时内', minutes: 120 },
  { code: 'BEFORE_CLOSE', label: '当场闭市前', minutes: null },
]

export const QUICK_INSPECTION_TEMPLATES = [
  '熟食/现制食品未加盖防尘罩或未生熟分开，须立即整改。',
  '操作台面与垃圾桶未密闭清洁，存在交叉污染隐患。',
  '从业人员未规范佩戴口罩/手套或防油垫铺设不到位。',
]

export const QUICK_REVIEW_CLOSE_REASON = '现场复查已核实商户提交的说明与整改照片，符合本场卫生与经营要求，同意关闭。'

export const onsiteHost = role => ['ORGANIZER_ADMIN', 'ORGANIZER_STAFF'].includes(role)
export const onsiteEnded = site => site?.allocationStatus === 'ENDED_READ_ONLY'
export function canAllocate(app, role) {
  const decision = app?.decisions?.[0]
  return onsiteHost(role) && app?.statusCode === 'DECIDED' && app.reassessmentCode === 'CLEAR'
    && decision?.conclusionCode === 'ALLOW' && decision.effectStatusCode === 'CURRENT'
}
export function canAttend(site, role, authorized, kind) {
  return !!site && onsiteHost(role) && authorized && !onsiteEnded(site) && !site.attended && !!site.currentAllocation
    && ['NOT_CHECKED', 'EXCEPTION', 'PAUSED_QUALIFICATION'].includes(site.attendanceStatus)
    && (['MANUAL_MISSING', 'OFFLINE_PENDING'].includes(kind) || !site.qualificationBlocked)
}
export function canConfirmAttendance(site, role, authorized) {
  return !!site && onsiteHost(role) && authorized && !onsiteEnded(site)
    && ['MANUAL_PENDING', 'OFFLINE_PENDING', 'LATE_PENDING'].includes(site.attendanceStatus)
    && (site.attendanceStatus !== 'MANUAL_PENDING' || role === 'ORGANIZER_ADMIN')
}
export const canInspect = (site, role, authorized) => !!site && onsiteHost(role) && authorized && !onsiteEnded(site) && site.attended
export const canReviewRectification = (item, role, authorized) => !!item && onsiteHost(role) && authorized && item.stateCode === 'WAITING_RECHECK' && !!item.latestSubmissionRef
export const canCloseRectification = (item, role, authorized) => canReviewRectification(item, role, authorized) && item.evidenceComplete === true
export const canSubmitRectification = (item, role) => !!item && role === 'FOOD_MERCHANT' && item.stateCode !== 'CLOSED'
export function factData(fact) {
  try { return JSON.parse(fact.dataJson) } catch { return { 原始记录: fact.dataJson } }
}

function toUtcDate(value) {
  if (!value) return null
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value
  const raw = String(value).trim()
  if (!raw) return null
  const normalized = /(Z|[+-]\d{2}:\d{2})$/.test(raw) ? raw : `${raw}Z`
  const date = new Date(normalized)
  return Number.isNaN(date.getTime()) ? null : date
}

export function toLocalDateTimeInput(date) {
  if (!date || Number.isNaN(date.getTime())) return ''
  const pad = n => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

/**
 * 按快捷相对时限计算建议截止时间（仅作责任人确认参考，绝不自动绕过管理员边界或活动闭市时间）。
 */
export function computeRelativeDeadline(presetCode, { now = new Date(), marketPlannedEndAt = null, policyLimitAt = null } = {}) {
  const base = now instanceof Date ? now : new Date(now)
  const policyEnd = toUtcDate(policyLimitAt)
  const marketEnd = toUtcDate(marketPlannedEndAt)
  const cap = policyEnd || (marketEnd && marketEnd > base ? marketEnd : null)

  let target = null
  if (presetCode === 'BEFORE_CLOSE') {
    if (cap && cap > base) {
      // 当场闭市前预留 5 分钟缓冲（如不足 10 分钟则直接取上限前 1 分钟）
      const marginMs = cap.getTime() - base.getTime() > 10 * 60 * 1000 ? 5 * 60 * 1000 : 60 * 1000
      target = new Date(Math.max(base.getTime() + 60 * 1000, cap.getTime() - marginMs))
    } else {
      target = new Date(base.getTime() + 3 * 60 * 60 * 1000)
    }
  } else {
    const found = RELATIVE_DEADLINE_PRESETS.find(item => item.code === presetCode)
    const minutes = found?.minutes || 60
    target = new Date(base.getTime() + minutes * 60 * 1000)
  }

  let cappedBy = null
  if (cap && target > cap) {
    target = new Date(Math.max(base.getTime() + 60 * 1000, cap.getTime() - 60 * 1000))
    cappedBy = policyEnd ? '管理员边界' : '活动计划闭市时间'
  }
  return {
    presetCode,
    date: target,
    localInput: toLocalDateTimeInput(target),
    cappedBy,
  }
}

export function parseCheckinCode(raw) {
  const trimmed = String(raw || '').trim()
  if (!trimmed) return ''
  const onsiteMatch = trimmed.match(/ons_[0-9a-f]{32}/i)
  if (onsiteMatch) return `ONS:${onsiteMatch[0].toLowerCase()}`
  return trimmed
}

export function formatCountdown(dueAt, now = new Date()) {
  const due = toUtcDate(dueAt)
  if (!due) return { text: '未设期限', urgent: false, overdue: false, remainingMinutes: null }
  const diffMin = Math.round((due.getTime() - now.getTime()) / 60000)
  if (diffMin < 0) {
    const over = Math.abs(diffMin)
    const label = over >= 60 ? `${Math.floor(over / 60)} 小时 ${over % 60} 分钟` : `${over} 分钟`
    return { text: `已逾期 ${label}`, urgent: true, overdue: true, remainingMinutes: diffMin }
  }
  if (diffMin === 0) {
    return { text: '不足 1 分钟到期', urgent: true, overdue: false, remainingMinutes: 0 }
  }
  const label = diffMin >= 60 ? `${Math.floor(diffMin / 60)} 小时 ${diffMin % 60} 分钟` : `${diffMin} 分钟`
  return { text: `剩余 ${label}`, urgent: diffMin <= 60, overdue: false, remainingMinutes: diffMin }
}

/**
 * 零外部依赖生成紧凑的 SVG 定位码图形（确定性视觉码 + 明文编码），
 * 仅作现场快速定位商户记录标识，绝不取代服务端到场与资格实时核对。
 */
export function buildCheckinCodeSvg(code) {
  const text = String(code || '')
  const size = 21
  let hash = 2166136261
  for (let i = 0; i < text.length; i++) {
    hash ^= text.charCodeAt(i)
    hash = Math.imul(hash, 16777619)
  }
  const rects = []
  const isFinder = (r, c) =>
    (r < 7 && c < 7) || (r < 7 && c >= size - 7) || (r >= size - 7 && c < 7)
  const finderBit = (r, c) => {
    const lr = r >= size - 7 ? r - (size - 7) : r
    const lc = c >= size - 7 ? c - (size - 7) : c
    return lr === 0 || lr === 6 || lc === 0 || lc === 6 || (lr >= 2 && lr <= 4 && lc >= 2 && lc <= 4)
  }
  for (let r = 0; r < size; r++) {
    for (let c = 0; c < size; c++) {
      let dark = false
      if (isFinder(r, c)) {
        dark = finderBit(r, c)
      } else {
        const seed = Math.imul((r * 31 + c * 17) ^ hash, 2654435761) >>> 0
        dark = ((seed >> ((r + c) % 16)) & 1) === 1
      }
      if (dark) rects.push(`<rect x="${c + 2}" y="${r + 2}" width="1" height="1" fill="#19344a"/>`)
    }
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${size + 4} ${size + 4}" width="128" height="128" role="img" aria-label="入场定位码 ${text}"><rect width="100%" height="100%" fill="#ffffff"/>${rects.join('')}</svg>`
}
