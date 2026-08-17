import { createIdempotencyKey, request } from './http.js'

function mutationResult(result) {
  return {
    data: result.data,
    replayed: result.headers.get('Idempotency-Replayed') === 'true',
  }
}

export async function grantAuthorization(marketRef, payload) {
  const result = await request(`/markets/${encodeURIComponent(marketRef)}/authorizations`, {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}

export async function revokeAuthorization(marketRef, authorizationRef, payload) {
  const result = await request(`/markets/${encodeURIComponent(marketRef)}/authorizations/${encodeURIComponent(authorizationRef)}/revoke`, {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}

export async function assignReviewer(marketRef, payload) {
  const result = await request(`/markets/${encodeURIComponent(marketRef)}/reviewer-assignments`, {
    method: 'POST',
    headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: JSON.stringify(payload),
  })
  return mutationResult(result)
}
