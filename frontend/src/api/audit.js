import { request } from './http.js'

function queryString({ after = '', size = 20, from = '', to = '', action = '' } = {}) {
  const query = new URLSearchParams()
  if (after) query.set('page[after]', after)
  query.set('page[size]', String(size))
  if (from) query.set('from', from)
  if (to) query.set('to', to)
  if (action) query.set('action', action)
  return query.toString()
}

export async function getMemberHistory(organizerRef, memberRef, filters) {
  const result = await request(`/organizers/${encodeURIComponent(organizerRef)}/members/${encodeURIComponent(memberRef)}/history?${queryString(filters)}`)
  return result.body
}

export async function getAuthorizationHistory(marketRef, authorizationRef, filters) {
  const result = await request(`/markets/${encodeURIComponent(marketRef)}/authorizations/${encodeURIComponent(authorizationRef)}/history?${queryString(filters)}`)
  return result.body
}

export async function getReviewerHistory(marketRef, assignmentRef, filters) {
  const result = await request(`/markets/${encodeURIComponent(marketRef)}/reviewer-assignments/${encodeURIComponent(assignmentRef)}/history?${queryString(filters)}`)
  return result.body
}
