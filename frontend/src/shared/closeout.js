export const closeoutLabels = {
  PROCESSING: '尚未进行结束检查', END_CHECKING: '结束检查中', NORMAL_COMPLETED: '正常完成', MINIMAL_ARCHIVED: '带未解决异常的最小归档',
  PENDING: '等待人工确认', PUBLISHED: '已公开', WITHDRAWN: '已撤回公开', ENDED_OFFLINE: '活动期依据已失效，默认下线', NONE: '尚未公开',
  ACTIVE: '活动期', POST_EVENT: '活动后继续公开', PROPOSE: '管理员提案', MERCHANT_CONFIRMED: '商户本人确认', PUBLISH: '管理员发布', WITHDRAW: '管理员撤回',
  BATCH_PUBLISH: '主办方按报名授权批量发布', MERCHANT_WITHDRAWN: '商户本人单点撤回下线',
  APPLICATION_CONSENT: '报名协议活动期预授权', MANUAL_CONFIRMATION: '逐对象人工确认',
  GRANTED: '报名已勾选活动期授权', NOT_GRANTED: '报名未勾选公开授权',
}
export const criticalCount = check => (check?.openRectifications || 0) + (check?.unhandledInspections || 0) + (check?.pendingAttendance || 0)
export const canCheckCompletion = (state, market, role) => role === 'ORGANIZER_ADMIN' && ['PROCESSING', 'END_CHECKING'].includes(state?.stateCode)
  && ['FACT_ENDED', 'CANCELED', 'TERMINATED'].includes(market?.lifecycleStatus)
export const canComplete = (state, market, role) => canCheckCompletion(state, market, role) && state?.stateCode === 'END_CHECKING'
  && !!state.latestCheck && criticalCount(state.latestCheck) === 0
export const canArchive = (state, market, role) => canCheckCompletion(state, market, role) && state?.stateCode === 'END_CHECKING'
  && !!state.latestCheck && criticalCount(state.latestCheck) > 0
export const canConfirmPublication = (item, role) => role === 'FOOD_MERCHANT' && item?.stateCode === 'PENDING'
  && !!item.merchantDisplayName && !item.merchantConfirmed
export const canPublish = (item, role, market) => role === 'ORGANIZER_ADMIN' && item?.stateCode === 'PENDING'
  && market?.publicStatus === 'PUBLISHED' && (!item.merchantDisplayName || item.merchantConfirmed)
export const canMerchantWithdrawPublication = (item, role) => role === 'FOOD_MERCHANT'
  && ['PUBLISHED', 'PENDING'].includes(item?.stateCode)
export function parseSnapshot(value) { try { const parsed = JSON.parse(value); return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : null } catch { return null } }
