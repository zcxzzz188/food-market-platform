import { createIdempotencyKey, request } from './http.js'
import { pageQuery } from './query.js'

const enc = encodeURIComponent
const marketPath = ref => `/markets/${enc(ref)}`
const publicationPath = ref => `/participation-publications/${enc(ref)}`
async function get(path) { return (await request(path, { cache: 'no-store' })).data }
async function post(path, payload) {
  return (await request(path, { method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() }, body: JSON.stringify(payload) })).data
}
export const getCompletion = ref => get(`${marketPath(ref)}/completion`)
export function commandCompletion(ref, command, payload) {
  if (!['end-checks', 'normal-completions', 'minimal-archives'].includes(command)) throw new Error('未知完成操作。')
  return post(`${marketPath(ref)}/${command}`, payload)
}
export const getEndChecks = (ref, page) => get(`${marketPath(ref)}/end-checks?${pageQuery(page)}`)
export const getParticipationPublication = ref => get(`/onsite-participations/${enc(ref)}/publication`)
export const proposePublication = (ref, payload) => post(`/onsite-participations/${enc(ref)}/publication-proposals`, payload)
export const confirmPublication = (ref, payload) => post(`${publicationPath(ref)}/merchant-confirmations`, payload)
export const decidePublication = (ref, payload) => post(`${publicationPath(ref)}/decisions`, payload)
export const merchantWithdrawPublication = (ref, payload) => post(`${publicationPath(ref)}/merchant-withdrawals`, payload)
export const getBatchPublicationPreview = ref => get(`${marketPath(ref)}/publications/batch-preview`)
export const batchPublishPublications = (ref, payload) => post(`${marketPath(ref)}/publications/batch-publish`, payload)
export const merchantWithdrawApplicationConsent = (applicationRef, payload) => post(`/applications/${enc(applicationRef)}/publication-consent/withdraw`, payload)
export const getPublicationHistory = (ref, page) => get(`${publicationPath(ref)}/history?${pageQuery(page)}`)
export async function listPublicParticipations(ref, page) {
  return (await request(`/public/markets/${enc(ref)}/participations?${pageQuery(page)}`, { auth: false, cache: 'no-store' })).data
}
