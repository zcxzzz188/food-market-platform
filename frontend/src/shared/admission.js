export const applicationStates = {
  DRAFT: '尚未正式提交', SUBMITTED: '已提交，等待活动级处理', READY: '复核完成，等待参加决定', SPECIAL_PENDING: '食品摊贩专项确认中',
  CORRECTION_REQUIRED: '活动材料需要补正', REVIEW_REQUIRED: '受影响内容重新审核中', PAUSED_CERTIFICATION: '因商户认证失效暂停', WAITING_MERCHANT_CONFIRMATION: '认证恢复，等待商户确认',
  WAITING_ORGANIZER_RECHECK: '等待主办方重新检查', PAUSED_ORGANIZER: '因主办组织认证异常暂停',
  DECIDED: '已作出参加决定', WITHDRAWN: '商户撤回结束', ENDED_ACTIVITY: '活动无法继续，申请结束',
}
export const materialLabels = {
  'MAT-ACT-001': '申请与拟经营项目声明', 'MAT-ACT-002': '活动条件与食安义务确认', 'MAT-ACT-003': '本场双认证最小摘要快照',
  'MAT-ACT-004': '固定经营商户差异说明', 'MAT-ACT-005': '本活动摊贩专项支持说明', 'MAT-ACT-006': '接触直接入口食品人员健康证明最小摘要',
  'MAT-ACT-007': '举办前报告／回执', 'MAT-ACT-008': '入场核验留存清单与食安责任确认', 'MAT-ACT-009': '本活动公开依据与确认', 'MAT-ACT-010': '场地／设施／加工／消防专项说明',
}
export function terminalApplication(app) {
  return !app || ['WITHDRAWN', 'ENDED_ACTIVITY'].includes(app.statusCode)
}
export function admissionBlocked(app) {
  return terminalApplication(app) || ['PAUSED_CERTIFICATION', 'WAITING_MERCHANT_CONFIRMATION', 'PAUSED_ORGANIZER'].includes(app.statusCode)
    || ['CERTIFICATION_INVALID', 'ORGANIZER_INVALID'].includes(app.reassessmentCode)
}
export function dualCertificationUsable(current) {
  return !!current && current.subjectUsable === true && current.qualificationUsable === true
}
export function canDecideApplication(app, role, checked) {
  return ['ORGANIZER_ADMIN', 'ORGANIZER_STAFF'].includes(role) && checked && !admissionBlocked(app)
    && app.reviewAccepted && app.reassessmentCode === 'CLEAR'
    && ['READY', 'SPECIAL_PENDING', 'DECIDED'].includes(app.statusCode)
    && !app.decisions?.some(d => d.effectStatusCode === 'CURRENT')
}
export function canSubmitSpecial(app, role, checked) {
  return ['ORGANIZER_ADMIN', 'ORGANIZER_STAFF'].includes(role) && checked && !admissionBlocked(app)
    && app.merchantTypeCode === 'FOOD_STALL' && app.specialRequired && app.reviewAccepted
    && !app.decisions?.some(d => d.effectStatusCode === 'CURRENT')
}
export function activityMaterialCodes(app) {
  const conditional = (app?.currentActivityBasis?.materialCodes || []).filter((code) => /^MAT-ACT-00[6-9]$|^MAT-ACT-010$/.test(code))
  return [app?.merchantTypeCode === 'FOOD_STALL' ? 'MAT-ACT-005' : 'MAT-ACT-004', ...conditional]
}
