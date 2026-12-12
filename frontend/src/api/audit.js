import { request } from './http.js'
import { pageQuery } from './query.js'

export async function getMemberHistory(organizerRef, memberRef, filters) {
  const result = await request(`/organizers/${encodeURIComponent(organizerRef)}/members/${encodeURIComponent(memberRef)}/history?${pageQuery(filters)}`)
  return result.data
}

export async function getAuthorizationHistory(marketRef, authorizationRef, filters) {
  const result = await request(`/markets/${encodeURIComponent(marketRef)}/authorizations/${encodeURIComponent(authorizationRef)}/history?${pageQuery(filters)}`)
  return result.data
}

export async function getReviewerHistory(marketRef, assignmentRef, filters) {
  const result = await request(`/markets/${encodeURIComponent(marketRef)}/reviewer-assignments/${encodeURIComponent(assignmentRef)}/history?${pageQuery(filters)}`)
  return result.data
}
