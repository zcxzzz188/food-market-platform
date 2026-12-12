import { createIdempotencyKey, request } from './http.js'
import { pageQuery } from './query.js'

function mutationResult(result) {
  return {
    data: result.data,
    replayed: result.headers.get('Idempotency-Replayed') === 'true',
  }
}

export async function listMembers(organizerRef, page) {
  const result = await request(`/organizers/${encodeURIComponent(organizerRef)}/members?${pageQuery(page)}`)
  return result.data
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

export async function listOrganizers(filters) {
  return (await request(`/organizers?${pageQuery(filters)}`)).data
}

export async function getOrganizerCertification(organizerRef) {
  return (await request(`/organizers/${encodeURIComponent(organizerRef)}/certification`)).data
}

export async function getOrganizerCertificationHistory(organizerRef, page) {
  return (await request(`/organizers/${encodeURIComponent(organizerRef)}/certification/history?${pageQuery(page)}`)).data
}

export async function submitOrganizerCertification(organizerRef, kind, body) {
  const suffix = { FIRST: '', CORRECTION: '/corrections', NORMAL_UPDATE: '/updates', REAUTHENTICATION: '/reauthentication' }[kind]
  if (suffix === undefined) throw new Error('请选择认证提交类型。')
  return (await request(`/organizers/${encodeURIComponent(organizerRef)}/certification${suffix}`, {
    method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() }, body,
  })).data
}

export async function decideOrganizerCertification(organizerRef, payload) {
  return (await request(`/organizers/${encodeURIComponent(organizerRef)}/certification/decision`, {
    method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() }, body: JSON.stringify(payload),
  })).data
}

export async function invalidateOrganizerCertification(organizerRef, payload) {
  return (await request(`/organizers/${encodeURIComponent(organizerRef)}/certification/invalidation`, {
    method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() }, body: JSON.stringify(payload),
  })).data
}

export async function readOrganizerMaterial(organizerRef, materialRef) {
  return (await request(`/organizers/${encodeURIComponent(organizerRef)}/certification/materials/${encodeURIComponent(materialRef)}`, {
    responseType: 'blob', cache: 'no-store',
  })).data
}
