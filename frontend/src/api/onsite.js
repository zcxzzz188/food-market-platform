import { createIdempotencyKey, request } from './http.js'
import { pageQuery } from './query.js'

const enc = encodeURIComponent
const sitePath = ref => `/onsite-participations/${enc(ref)}`
const casePath = ref => `/rectifications/${enc(ref)}`
async function get(path) { return (await request(path, { cache: 'no-store' })).data }
async function post(path, payload, idempotencyKey = createIdempotencyKey()) {
  return (await request(path, { method: 'POST', headers: { 'Idempotency-Key': idempotencyKey }, body: JSON.stringify(payload) })).data
}

export const listAccessibleOnsiteMarkets = () => get('/onsite/markets')
export const listAllocationCandidates = marketRef => get(`/markets/${enc(marketRef)}/onsite-candidates`)
export const lookupOnsite = (marketRef, code) => get(`/markets/${enc(marketRef)}/onsite-lookup?code=${enc(code)}`)
export const listOnsite = (marketRef, page) => get(`${marketRef ? `/markets/${enc(marketRef)}/onsite-participations` : '/onsite-participations'}?${pageQuery(page)}`)
export const getOnsite = ref => get(sitePath(ref))
export const listBooths = (marketRef, page) => get(`/markets/${enc(marketRef)}/booths?${pageQuery(page)}`)
export const createBooth = (marketRef, payload) => post(`/markets/${enc(marketRef)}/booths`, payload)
export const getDeadlinePolicy = marketRef => get(`/markets/${enc(marketRef)}/onsite-deadline-policy`)
export const setDeadlinePolicy = (marketRef, payload) => post(`/markets/${enc(marketRef)}/onsite-deadline-policy`, payload)
export const allocateBooth = (applicationRef, payload) => post(`/activity-applications/${enc(applicationRef)}/booth-allocations`, payload)
export function commandOnsite(ref, command, payload, idempotencyKey) {
  if (!['booth-adjustments', 'booth-releases', 'eligibility-checks', 'attendance', 'attendance-confirmations', 'dispositions', 'inspections'].includes(command)) throw new Error('未知现场操作。')
  return post(`${sitePath(ref)}/${command}`, payload, idempotencyKey || createIdempotencyKey())
}
export const listInspections = (ref, page) => get(`${sitePath(ref)}/inspections?${pageQuery(page)}`)
export const createRectification = (inspectionRef, payload, idempotencyKey) => post(`/inspections/${enc(inspectionRef)}/rectifications`, payload, idempotencyKey || createIdempotencyKey())
export const listRectifications = (ref, page) => get(`${sitePath(ref)}/rectifications?${pageQuery(page)}`)
export const getRectification = ref => get(casePath(ref))
export function commandRectification(ref, command, payload, idempotencyKey) {
  if (!['submissions', 'reviews', 'deadline-updates'].includes(command)) throw new Error('未知整改操作。')
  return post(`${casePath(ref)}/${command}`, payload, idempotencyKey || createIdempotencyKey())
}
export const sendEntryReminders = (marketRef, payload = {}) => post(`/markets/${enc(marketRef)}/entry-reminders`, payload)
export const sendDueReminder = (rectificationRef, payload = {}) => post(`${casePath(rectificationRef)}/due-reminders`, payload)
export const getOnsiteHistory = (ref, page) => get(`${sitePath(ref)}/history?${pageQuery(page)}`)
export async function downloadOnsiteFile(ref, factRef, fileRef) {
  return (await request(`${sitePath(ref)}/facts/${enc(factRef)}/files/${enc(fileRef)}`, { responseType: 'blob', cache: 'no-store' })).data
}
export async function uploadOnsiteFile(file) {
  if (!file || !['image/png', 'image/jpeg', 'application/pdf'].includes(file.type) || file.size < 1 || file.size > 10 * 1024 * 1024) throw new Error('附件须为 1 B–10 MiB 的 PNG、JPEG 或 PDF。')
  const digest = await crypto.subtle.digest('SHA-256', await file.arrayBuffer())
  const objectSha256 = Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, '0')).join('')
  const intent = await post('/files/upload-intents', { businessPurposeCode: 'ONSITE_EVIDENCE', objectMime: file.type, objectSizeBytes: file.size, objectSha256 })
  const body = new FormData(); body.append('file', file, file.name)
  return (await request(`/files/${enc(intent.fileRef)}/complete`, { method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() }, body })).data
}
