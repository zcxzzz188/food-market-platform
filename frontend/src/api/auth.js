import { createIdempotencyKey, getAccessToken, rawRequest, readCookie, request, setAccessToken } from './http.js'

export async function login(payload) {
  const result = await rawRequest('/auth/login', {
    method: 'POST',
    auth: false,
    retry: false,
    body: JSON.stringify(payload),
  })
  setAccessToken(result.data?.accessToken)
  return result.data
}

export async function refreshSession() {
  const csrfToken = readCookie('csrf_token')
  if (!csrfToken) throw new Error('缺少 CSRF Cookie。')
  const result = await rawRequest('/auth/refresh', {
    method: 'POST',
    auth: false,
    retry: false,
    headers: { 'X-CSRF-Token': csrfToken },
  })
  setAccessToken(result.data?.accessToken)
  return result.data
}

export async function getCurrentContext() {
  const result = await request('/me/context')
  return result.data
}

export async function logout() {
  const csrfToken = readCookie('csrf_token')
  const headers = {
    'Idempotency-Key': createIdempotencyKey(),
  }
  if (csrfToken) {
    headers['X-CSRF-Token'] = csrfToken
  }
  const result = await rawRequest('/auth/logout', {
    method: 'POST',
    auth: false,
    retry: false,
    headers,
  })
  setAccessToken(null)
  return {
    status: result.status,
    replayed: result.headers.get('Idempotency-Replayed') === 'true',
  }
}

export { getAccessToken }
