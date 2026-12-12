const configuredBase = import.meta.env?.VITE_API_BASE_URL || '/api/v1'
export const API_BASE_URL = configuredBase.replace(/\/$/, '')

let accessToken = null
let refreshInFlight = null

export class ApiError extends Error {
  constructor(status, body, response) {
    super(body?.msg || `请求失败（${status}）`)
    this.name = 'ApiError'
    this.status = status
    this.body = body || {}
    this.requestId = response?.headers.get('X-Request-Id') || ''
    this.response = response
  }
}

export function setAccessToken(token) {
  accessToken = token || null
}

export function getAccessToken() {
  return accessToken
}

export function readCookie(name) {
  const prefix = `${name}=`
  const item = document.cookie.split('; ').find((entry) => entry.startsWith(prefix))
  return item ? decodeURIComponent(item.slice(prefix.length)) : ''
}

export function createIdempotencyKey() {
  if (window.crypto?.randomUUID) return window.crypto.randomUUID()
  return `${Date.now()}-${Math.random().toString(16).slice(2)}`
}

async function readBody(response) {
  if (response.status === 204) return null
  const text = await response.text()
  if (!text) return null
  try {
    return JSON.parse(text)
  } catch {
    return { msg: '服务端返回了无法解析的响应。' }
  }
}

async function requestOnce(path, options = {}) {
  const headers = new Headers(options.headers || {})
  if (options.body !== undefined && options.body !== null && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  if (accessToken && options.auth !== false) {
    headers.set('Authorization', `Bearer ${accessToken}`)
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    headers,
    credentials: 'include',
  })
  const body = response.ok && options.responseType === 'blob' ? await response.blob() : await readBody(response)
  if (!response.ok) throw new ApiError(response.status, body, response)

  return {
    status: response.status,
    body,
    data: body && Object.hasOwn(body, 'data') ? body.data : body,
    headers: response.headers,
    requestId: response.headers.get('X-Request-Id') || '',
  }
}

async function refreshAccessToken() {
  const csrfToken = readCookie('csrf_token')
  if (!csrfToken) throw new Error('缺少 CSRF Cookie。')

  const result = await requestOnce('/auth/refresh', {
    method: 'POST',
    auth: false,
    headers: { 'X-CSRF-Token': csrfToken },
    retry: false,
  })
  setAccessToken(result.data?.accessToken)
  if (typeof globalThis.window?.dispatchEvent === 'function' && typeof CustomEvent === 'function') {
    globalThis.window.dispatchEvent(new CustomEvent('auth-refreshed', { detail: result.data }))
  }
  return result
}

export async function rawRequest(path, options = {}) {
  return requestOnce(path, options)
}

export async function request(path, options = {}) {
  try {
    return await requestOnce(path, options)
  } catch (error) {
    const canRefresh = error instanceof ApiError
      && error.status === 401
      && options.retry !== false
      && options.auth !== false
      && !path.startsWith('/auth/')

    if (!canRefresh) throw error

    if (!refreshInFlight) {
      refreshInFlight = refreshAccessToken().finally(() => {
        refreshInFlight = null
      })
    }

    try {
      await refreshInFlight
      return await requestOnce(path, { ...options, retry: false })
    } catch (refreshError) {
      setAccessToken(null)
      if (typeof globalThis.window?.dispatchEvent === 'function' && typeof CustomEvent === 'function') {
        globalThis.window.dispatchEvent(new CustomEvent('auth-expired'))
      }
      throw refreshError
    }
  }
}
