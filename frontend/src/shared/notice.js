export const REACH_STATE_LABELS = {
  SENT: '已发送（待确认送达）',
  DELIVERED: '已送达收件箱（待阅读）',
  READ: '已读（待收件人确认）',
  CONFIRMED: '收件人已确认',
  FAILED: '发送失败（需责任人跟进）',
}

export const CHANNEL_LABELS = {
  IN_APP: '站内通知',
  EMAIL: '邮件通道',
}

export const CHANNEL_STATUS_LABELS = {
  SENT: '已发送（邮件服务器已受理，不代表已读或已行动）',
  DELIVERED: '已送达收件箱（不代表已读或已行动）',
  FAILED: '发送失败',
}

export const FOLLOWUP_STATUS_LABELS = {
  NONE: '无需跟进',
  PENDING: '待责任人跟进',
  RESOLVED: '已人工跟进处理',
}

export const FOLLOWUP_CHANNEL_LABELS = {
  MANUAL_CONTACT: '人工电话／现场联系',
  TASK_CARD_FORWARDED: '已转发任务卡兜底',
  EMAIL_RETRIED: '邮件重试已受理',
}

/**
 * 构建“已发送 → 已送达 → 已读 → 已确认”四阶段状态轨迹，绝不把发出等同于对方已收悉并行动。
 */
export function buildReachTimeline(notification) {
  if (!notification) return []
  const failed = notification.reachStateCode === 'FAILED'
  return [
    { key: 'SENT', label: '已发送', done: Boolean(notification.sentAt || notification.availableAt), time: notification.sentAt || notification.availableAt || null },
    { key: 'DELIVERED', label: '已送达', done: !failed && Boolean(notification.deliveredAt || notification.availableAt), time: failed ? null : (notification.deliveredAt || notification.availableAt || null) },
    { key: 'READ', label: '已读', done: Boolean(notification.readAt), time: notification.readAt || null },
    { key: 'CONFIRMED', label: '已确认', done: Boolean(notification.confirmedAt), time: notification.confirmedAt || null },
  ]
}
