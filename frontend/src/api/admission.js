import { createIdempotencyKey, request } from './http.js'
import { pageQuery } from './query.js'

const appPath = (ref) => `/activity-applications/${encodeURIComponent(ref)}`
export async function listApplications(marketRef, filters) {
  return (await request(`${marketRef ? `/markets/${encodeURIComponent(marketRef)}/applications` : '/activity-applications'}?${pageQuery(filters)}`, { cache: 'no-store' })).data
}
export async function getApplication(ref) {
  return (await request(appPath(ref), { cache: 'no-store' })).data
}
export async function getApplicationHistory(ref, page) {
  return (await request(`${appPath(ref)}/history?${pageQuery(page)}`, { cache: 'no-store' })).data
}
async function post(path, payload) {
  return (await request(path, { method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() }, ...(payload === undefined ? {} : { body: payload instanceof FormData ? payload : JSON.stringify(payload) }) })).data
}
export function createApplication(marketRef) {
  return post(`/markets/${encodeURIComponent(marketRef)}/applications`)
}
const commands = ['submissions', 'material-updates', 'eligibility-checks', 'continuation-confirmations', 'withdrawals', 'reviews', 'correction-requests', 'special-confirmations', 'decisions', 'reassessment-requests']
export function commandApplication(ref, command, payload) {
  if (!commands.includes(command)) throw new Error('未知活动申请操作。')
  return post(`${appPath(ref)}/${command}`, payload)
}
export async function uploadActivityFile(file) {
  if (!file || !['image/png', 'image/jpeg', 'application/pdf'].includes(file.type) || file.size < 1 || file.size > 10 * 1024 * 1024) throw new Error('附件须为 1 B–10 MiB 的 PNG、JPEG 或 PDF。')
  const digest = await crypto.subtle.digest('SHA-256', await file.arrayBuffer())
  const objectSha256 = Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, '0')).join('')
  const intent = await post('/files/upload-intents', { businessPurposeCode: 'ACTIVITY_ADMISSION_MATERIAL', objectMime: file.type, objectSizeBytes: file.size, objectSha256 })
  const form = new FormData()
  form.append('file', file, file.name)
  return post(`/files/${encodeURIComponent(intent.fileRef)}/complete`, form)
}
export async function downloadActivityFile(ref, materialRef, fileRef) {
  return (await request(`${appPath(ref)}/materials/${encodeURIComponent(materialRef)}/files/${encodeURIComponent(fileRef)}`, { responseType: 'blob', cache: 'no-store' })).data
}
