import { createIdempotencyKey, request } from './http.js'
import { pageQuery } from './query.js'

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

export async function listMarkets(filters) {
  return (await request(`/markets?${pageQuery(filters)}`)).data
}

export async function getMarket(marketRef) {
  return (await request(`/markets/${encodeURIComponent(marketRef)}`)).data
}

export async function createMarket(payload) {
  return (await request('/markets', {
    method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() }, body: JSON.stringify(payload),
  })).data
}

export async function updateMarket(marketRef, payload) {
  return (await request(`/markets/${encodeURIComponent(marketRef)}`, {
    method: 'PATCH', headers: { 'Idempotency-Key': createIdempotencyKey() }, body: JSON.stringify(payload),
  })).data
}

export async function regenerateMarketInviteLink(marketRef) {
  return (await request(`/markets/${encodeURIComponent(marketRef)}/invite-link/regenerate`, {
    method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() },
  })).data
}

export async function listRecruitingMarkets(filters) {
  return (await request(`/recruitment/markets?${pageQuery(filters)}`, { cache: 'no-store' })).data
}

export async function getInviteLanding(inviteToken, { auth = false } = {}) {
  return (await request(`/public/recruitment/invites/${encodeURIComponent(inviteToken)}`, { auth, cache: 'no-store' })).data
}

export async function commandMarket(marketRef, command, payload) {
  return (await request(`/markets/${encodeURIComponent(marketRef)}/${command}`, {
    method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() }, body: JSON.stringify(payload),
  })).data
}

export async function getMarketHistory(marketRef, kind, page) {
  return (await request(`/markets/${encodeURIComponent(marketRef)}/${kind}-history?${pageQuery(page)}`)).data
}

export async function listPublicMarkets(filters) {
  return (await request(`/public/markets?${pageQuery(filters)}`, { auth: false, cache: 'no-store' })).data
}

export async function getPublicMarket(marketRef) {
  return (await request(`/public/markets/${encodeURIComponent(marketRef)}`, { auth: false, cache: 'no-store' })).data
}
