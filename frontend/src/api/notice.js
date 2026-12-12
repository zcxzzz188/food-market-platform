import { request } from './http.js'
import { pageQuery } from './query.js'

const enc = encodeURIComponent

export async function listNotifications(filters) {
  const result = await request(`/me/notifications?${pageQuery(filters)}`)
  return result.data
}

export async function markNotificationRead(notificationRef) {
  const result = await request(`/me/notifications/${enc(notificationRef)}/read`, {
    method: 'POST',
  })
  return result.data
}

export async function confirmNotification(notificationRef, confirmNote = '') {
  const result = await request(`/me/notifications/${enc(notificationRef)}/confirm`, {
    method: 'POST',
    body: JSON.stringify({ confirmNote: confirmNote || null }),
  })
  return result.data
}

export async function getContactSettings() {
  const result = await request('/me/contact-settings', { cache: 'no-store' })
  return result.data
}

export async function updateContactSettings(payload) {
  const result = await request('/me/contact-settings', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
  return result.data
}

export async function listNotificationFollowups(filters) {
  const result = await request(`/notifications/followups?${pageQuery(filters)}`, { cache: 'no-store' })
  return result.data
}

export async function retryNotificationEmail(notificationRef) {
  const result = await request(`/notifications/${enc(notificationRef)}/retry-email`, {
    method: 'POST',
  })
  return result.data
}

export async function recordNotificationFollowup(notificationRef, payload) {
  const result = await request(`/notifications/${enc(notificationRef)}/followup`, {
    method: 'POST',
    body: JSON.stringify(payload),
  })
  return result.data
}

export async function listTodos(filters) {
  const result = await request(`/me/todos?${pageQuery(filters)}`)
  return result.data
}

export async function acknowledgeTodo(todoRef, expectedVersion) {
  const result = await request(`/todos/${enc(todoRef)}/acknowledge`, {
    method: 'POST',
    body: JSON.stringify({ expectedVersion }),
  })
  return result.data
}
