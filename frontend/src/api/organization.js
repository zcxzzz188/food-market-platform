import { createIdempotencyKey, request } from './http.js'

function pageQuery({ after = '', size = 20 } = {}) {
  const query = new URLSearchParams()
  if (after) query.set('page[after]', after)
  query.set('page[size]', String(size))
  return query.toString()
}

function mutationResult(result) {
  return {
    data: result.data,
    replayed: result.headers.get('Idempotency-Replayed') === 'true',
  }
}

export async function listMembers(organizerRef, page) {
  const result = await request(`/organizers/${encodeURIComponent(organizerRef)}/members?${pageQuery(page)}`)
  return result.body
}

export async function grantMember(organizerRef, payload) {
  const result = await request(`/organizers/${encodeURIComponent(organizerRef)}/members`, {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}

export async function revokeMember(organizerRef, memberRef, payload) {
  const result = await request(`/organizers/${encodeURIComponent(organizerRef)}/members/${encodeURIComponent(memberRef)}/revoke`, {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}
