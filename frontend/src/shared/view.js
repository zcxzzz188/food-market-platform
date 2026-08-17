export function formatDate(value) {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date)
}

export function toIso(value) {
  if (!value) return null
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toISOString()
}

export function localDateTime() {
  const date = new Date(Date.now() + 5 * 60 * 1000)
  const offset = date.getTimezoneOffset()
  const local = new Date(date.getTime() - offset * 60 * 1000)
  return local.toISOString().slice(0, 16)
}

export function refText(value) {
  return value || '—'
}

export function targetText(target) {
  if (!target) return '无关联资源'
  return `${target.type || '资源'} · ${target.ref || '—'}`
}

export function errorText(error) {
  const code = error?.body?.code
  const messages = {
    AUTHENTICATION_FAILED: '登录信息无法验证，请检查账号状态或凭据。',
    UNAUTHENTICATED: '登录状态已失效，请重新登录。',
    FORBIDDEN: '当前身份没有执行此操作的权限。',
    FORBIDDEN_OR_NOT_FOUND: '目标不可访问。',
    REFRESH_REJECTED: '安全会话已失效，请重新登录。',
    CSRF_REJECTED: '安全校验失败，请刷新页面后重试。',
    IDEMPOTENCY_KEY_CONFLICT: '请求标识已用于其他语义的请求，请重新提交。',
    CONCURRENCY_CONFLICT: '数据已被其他操作更新，请刷新后重试。',
    CONFLICT: '当前数据状态不允许继续操作。',
    REVIEWER_NOT_AUTHORIZED: '指定人员不是当前有效授权成员。',
    REQUIRED_TODO_UNAVAILABLE: '关键待办暂时无法落库，业务没有提交。',
    VALIDATION_FAILED: '请求字段不符合接口约束。',
  }
  return messages[code] || (error?.status >= 500 ? '服务暂时不可用，请稍后重试。' : '请求未完成，请检查输入后重试。')
}

export function neutralNotFound(error) {
  return error?.status === 404 || error?.body?.code === 'FORBIDDEN_OR_NOT_FOUND'
}
