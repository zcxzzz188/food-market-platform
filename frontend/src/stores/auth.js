import { reactive } from 'vue'
import { getCurrentContext, login as loginRequest, logout as logoutRequest, refreshSession } from '../api/auth.js'
import { ApiError, getAccessToken, readCookie, setAccessToken } from '../api/http.js'

export const authState = reactive({
  accessToken: null,
  context: null,
  initializing: true,
  loading: false,
  error: null,
})

function applySession(data) {
  authState.accessToken = data?.accessToken || getAccessToken()
  authState.context = data?.context || authState.context
  authState.error = null
}

export async function login(credentials) {
  authState.loading = true
  authState.error = null
  try {
    const data = await loginRequest(credentials)
    applySession(data)
    return data
  } catch (error) {
    authState.error = error
    throw error
  } finally {
    authState.loading = false
  }
}

export async function restoreSession() {
  if (!authState.initializing) return
  try {
    if (readCookie('csrf_token')) {
      const data = await refreshSession()
      applySession(data)
    }
  } catch {
    setAccessToken(null)
    authState.accessToken = null
    authState.context = null
  } finally {
    authState.initializing = false
  }
}

export async function loadContext() {
  const context = await getCurrentContext()
  authState.context = context
  return context
}

function clearLocalSession() {
  setAccessToken(null)
  authState.accessToken = null
  authState.context = null
}

export async function logout() {
  authState.loading = true
  authState.error = null
  try {
    await logoutRequest()
    clearLocalSession()
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      clearLocalSession()
      return
    }
    authState.error = error
    throw error
  } finally {
    authState.loading = false
  }
}

window.addEventListener('auth-refreshed', (event) => {
  applySession(event.detail)
})

window.addEventListener('auth-expired', () => {
  clearLocalSession()
})

export function roleLabel(role) {
  return {
    PLATFORM_ADMIN: '平台管理员',
    PLATFORM_CERT_REVIEWER: '平台认证审核员',
    ORGANIZER_ADMIN: '组织管理员',
    ORGANIZER_STAFF: '组织工作人员',
    FOOD_MERCHANT: '食品商户',
  }[role] || role || '未确认角色'
}
