import { createIdempotencyKey, request } from './http.js'
import { pageQuery } from './query.js'

async function post(path, payload) {
  return (await request(path, {
    method: 'POST', headers: { 'Idempotency-Key': createIdempotencyKey() },
    body: payload instanceof FormData ? payload : JSON.stringify(payload),
  })).data
}

export async function listMerchants(filters = {}) {
  return (await request(`/merchants?${pageQuery(filters)}`, { cache: 'no-store' })).data
}

export async function readMerchantCertificationFile(merchantRef, fileRef) {
  return (await request(`/merchants/${encodeURIComponent(merchantRef)}/certifications/files/${encodeURIComponent(fileRef)}`, {
    responseType: 'blob', cache: 'no-store',
  })).data
}

export async function registerMerchant(payload) {
  return post('/merchants/registrations', payload)
}

export async function completeMerchantRegistration(merchantRef, payload) {
  return post(`/merchants/${encodeURIComponent(merchantRef)}/registration-completion`, payload)
}

export async function getMerchantCertifications(merchantRef) {
  return (await request(`/merchants/${encodeURIComponent(merchantRef)}/certifications/current`, { cache: 'no-store' })).data
}

export async function getMerchantCertificationSummary(merchantRef) {
  return (await request(`/merchants/${encodeURIComponent(merchantRef)}/certification-summary`, { cache: 'no-store' })).data
}

export async function uploadCertificationFile(file) {
  if (!file || !['image/png', 'image/jpeg', 'application/pdf'].includes(file.type) || file.size < 1 || file.size > 10 * 1024 * 1024) {
    throw new Error('材料须为 1 B–10 MiB 的 PNG、JPEG 或 PDF。')
  }
  const digest = await globalThis.crypto.subtle.digest('SHA-256', await file.arrayBuffer())
  const objectSha256 = Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, '0')).join('')
  const intent = await post('/files/upload-intents', {
    businessPurposeCode: 'MERCHANT_CERTIFICATION_MATERIAL', objectMime: file.type,
    objectSizeBytes: file.size, objectSha256,
  })
  const form = new FormData()
  form.append('file', file, file.name || 'certification-material')
  return post(`/files/${encodeURIComponent(intent.fileRef)}/complete`, form)
}

export async function submitMerchantCertification(merchantRef, stage, payload) {
  if (!['subject', 'qualification'].includes(stage)) throw new Error('未知认证类型。')
  return post(`/merchants/${encodeURIComponent(merchantRef)}/${stage}-certifications/submissions`, payload)
}

export async function reviewMerchantCertification(submissionRef, payload) {
  return post(`/certification-submissions/${encodeURIComponent(submissionRef)}/reviews`, payload)
}

export async function createAiTask(submissionRef, taskTypeCode) {
  return post(`/certification-submissions/${encodeURIComponent(submissionRef)}/ai-tasks`, { taskTypeCode })
}

export async function readAiTask(taskRef) {
  return (await request(`/ai-tasks/${encodeURIComponent(taskRef)}`)).data
}

export function correctAiAssistance(taskRef, payload) {
  return post(`/ai-tasks/${encodeURIComponent(taskRef)}/assistance-corrections`, payload)
}

export async function ocrPrefillOnboarding(payload) {
  return (await request('/merchants/onboarding/ocr-prefill', {
    method: 'POST',
    body: JSON.stringify(payload),
  })).data
}

export async function submitMerchantOnboarding(payload) {
  return post('/merchants/onboarding/submissions', payload)
}

export async function getMerchantReviewWorkbench(merchantRef) {
  return (await request(`/merchants/${encodeURIComponent(merchantRef)}/review-workbench`, { cache: 'no-store' })).data
}

export async function submitWorkbenchDecisions(merchantRef, payload) {
  return post(`/merchants/${encodeURIComponent(merchantRef)}/review-workbench/decisions`, payload)
}

export async function assignMerchantWorkbench(merchantRef, payload = {}) {
  return post(`/merchants/${encodeURIComponent(merchantRef)}/review-workbench/assign`, payload)
}

export async function reportWorkbenchDispute(merchantRef, payload) {
  return post(`/merchants/${encodeURIComponent(merchantRef)}/review-workbench/report-dispute`, payload)
}
