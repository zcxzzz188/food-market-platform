export function formatDate(value) {
  if (!value) return '—'
  // Java 业务时间以 UTC 写入，LocalDateTime 响应不带时区后缀。
  const normalized = typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::[\d.]+)?$/.test(value) ? `${value}Z` : value
  const date = new Date(normalized)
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
  const date = new Date()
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
  const message = neutralNotFound(error) ? '目标不可访问。' : error?.body?.msg || error?.message || '请求未完成，请稍后重试。'
  return error?.requestId ? `${message}（请求编号：${error.requestId}）` : message
}

export function neutralNotFound(error) {
  return error?.status === 404 || error?.body?.code === 404001
}
