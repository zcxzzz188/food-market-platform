import { createIdempotencyKey, request } from './http.js'
import { pageQuery } from './query.js'

function mutationResult(result) {
  return {
    data: result.data,
    replayed: result.headers.get('Idempotency-Replayed') === 'true',
  }
}

export async function changeMyPassword(payload) {
  const result = await request('/me/password', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
  return result.data
}

export async function createManagedAccount(payload) {
  const result = await request('/admin/accounts', {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}

export async function createOrganizer(payload) {
  const result = await request('/organizers', {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}

export async function createOrganizerInvitation(organizerRef, payload) {
  const result = await request(`/organizers/${encodeURIComponent(organizerRef)}/invitations`, {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}

export async function listOrganizerInvitations(organizerRef, page) {
  const result = await request(`/organizers/${encodeURIComponent(organizerRef)}/invitations?${pageQuery(page)}`)
  return result.data
}

export async function listMyInvitations(page) {
  const result = await request(`/me/invitations?${pageQuery(page)}`)
  return result.data
}

export async function acceptMyInvitation(payload) {
  const result = await request('/me/invitations/accept', {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}
