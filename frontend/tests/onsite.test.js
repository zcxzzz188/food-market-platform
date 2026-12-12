import assert from 'node:assert/strict'
import { test } from 'node:test'
import { canAllocate, canAttend, canConfirmAttendance, canInspect, canReviewRectification, canCloseRectification, canSubmitRectification, factData } from '../src/shared/onsite.js'
import * as api from '../src/api/onsite.js'
import { rawRequest } from '../src/api/http.js'

globalThis.window = { crypto: globalThis.crypto }
const app = { statusCode: 'DECIDED', reassessmentCode: 'CLEAR', decisions: [{ conclusionCode: 'ALLOW', effectStatusCode: 'CURRENT' }] }
const site = { attendanceStatus: 'NOT_CHECKED', currentAllocation: {}, qualificationBlocked: false, attended: false, allocationStatus: 'ASSIGNED' }
test('只有当前允许决定显示可分配，拒绝/旧决定/重审/其他角色不放行', () => {
  assert.equal(canAllocate(app, 'ORGANIZER_STAFF'), true)
  for (const change of [{ statusCode: 'DRAFT' }, { reassessmentCode: 'CERTIFICATION_INVALID' }, { decisions: [] }, { decisions: [{ conclusionCode: 'DENY', effectStatusCode: 'CURRENT' }] }, { decisions: [{ conclusionCode: 'ALLOW', effectStatusCode: 'REVIEWING' }] }]) assert.equal(canAllocate({ ...app, ...change }, 'ORGANIZER_ADMIN'), false)
  for (const role of ['FOOD_MERCHANT', 'PLATFORM_ADMIN', 'PLATFORM_CERT_REVIEWER']) assert.equal(canAllocate(app, role), false)
})
test('资格失效暂停正常签到，补记与离线仅留待核对事实，不能直接经营', () => {
  assert.equal(canAttend(site, 'ORGANIZER_STAFF', true, 'NORMAL'), true)
  const invalid = { ...site, qualificationBlocked: true }
  assert.equal(canAttend(invalid, 'ORGANIZER_STAFF', true, 'NORMAL'), false)
  assert.equal(canAttend(invalid, 'ORGANIZER_STAFF', true, 'OFFLINE_PENDING'), true)
  for (const change of [{ currentAllocation: null }, { attended: true }, { allocationStatus: 'ENDED_READ_ONLY' }]) assert.equal(canAttend({ ...site, ...change }, 'ORGANIZER_ADMIN', true, 'MANUAL_MISSING'), false)
  assert.equal(canAttend(site, 'ORGANIZER_STAFF', false, 'NORMAL'), false)
})
test('补记确认只给管理员；客观巡查不因已签到后认证失效消失', () => {
  const pending = { ...site, attendanceStatus: 'MANUAL_PENDING' }
  assert.equal(canConfirmAttendance(pending, 'ORGANIZER_STAFF', true), false)
  assert.equal(canConfirmAttendance(pending, 'ORGANIZER_ADMIN', true), true)
  assert.equal(canInspect({ ...site, attended: true, qualificationBlocked: true }, 'ORGANIZER_STAFF', true), true)
  assert.equal(canInspect(site, 'ORGANIZER_STAFF', true), false)
  assert.equal(canInspect({ ...site, attended: true, allocationStatus: 'ENDED_READ_ONLY' }, 'ORGANIZER_ADMIN', true), false)
})
test('缺证据可提交但不能关闭；商户与平台无复查关闭入口；逾期不阻提交或复查', () => {
  const item = { stateCode: 'WAITING_RECHECK', latestSubmissionRef: 'hist_x', evidenceComplete: false, overdue: true }
  assert.equal(canSubmitRectification(item, 'FOOD_MERCHANT'), true)
  assert.equal(canReviewRectification(item, 'ORGANIZER_STAFF', true), true)
  assert.equal(canCloseRectification(item, 'ORGANIZER_STAFF', true), false)
  assert.equal(canCloseRectification({ ...item, evidenceComplete: true }, 'ORGANIZER_STAFF', true), true)
  for (const role of ['FOOD_MERCHANT', 'PLATFORM_ADMIN', 'PLATFORM_CERT_REVIEWER']) assert.equal(canCloseRectification({ ...item, evidenceComplete: true }, role, true), false)
  assert.equal(canSubmitRectification({ ...item, stateCode: 'CLOSED' }, 'FOOD_MERCHANT'), false)
  assert.equal(canCloseRectification({ ...item, evidenceComplete: true }, 'ORGANIZER_STAFF', false), false)
  assert.deepEqual(factData({ dataJson: '{"effectiveConclusion":"WAITING_EVIDENCE"}' }), { effectiveConclusion: 'WAITING_EVIDENCE' })
})
test('现场接口沿用分页/版本/幂等/私有下载契约，错误保留 msg 与请求编号', async () => {
  const network = globalThis.fetch, calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    if (url.endsWith('/denied')) return new Response(JSON.stringify({ code: 422035, msg: '现场门禁未满足' }), { status: 422, headers: { 'X-Request-Id': 'req_denied' } })
    return options.responseType === 'blob' ? new Response('fictional') : new Response(JSON.stringify({ code: 200, msg: '成功', data: { fileRef: 'obj_test' } }))
  }
  try {
    await api.listOnsite(null, { pageNum: 2, pageSize: 1 }); await api.listOnsite('mkt_test', { pageNum: 3 }); await api.getOnsite('ons_test')
    await api.listBooths('mkt_test', { pageNum: 2 }); await api.createBooth('mkt_test', { code: 'A', label: '虚构' })
    await api.getDeadlinePolicy('mkt_test'); await api.setDeadlinePolicy('mkt_test', { expectedVersion: 3 })
    await api.allocateBooth('app_test', { expectedVersion: 4, boothRef: 'bth_test' })
    for (const command of ['booth-adjustments', 'booth-releases', 'eligibility-checks', 'attendance', 'attendance-confirmations', 'dispositions', 'inspections']) await api.commandOnsite('ons_test', command, { expectedVersion: 5 })
    await api.listInspections('ons_test', { pageNum: 2 }); await api.createRectification('insp_test', { expectedVersion: 6 })
    await api.listRectifications('ons_test', { pageNum: 3 }); await api.getRectification('rect_test')
    for (const command of ['submissions', 'reviews', 'deadline-updates']) await api.commandRectification('rect_test', command, { expectedVersion: 7 })
    await api.getOnsiteHistory('ons_test', { pageNum: 4 }); await api.downloadOnsiteFile('ons_test', 'hist_test', 'obj_test')
    await api.uploadOnsiteFile(new File(['fictional'], 'fictional.png', { type: 'image/png' }))
    assert.match(calls[0].url, /pageNum=2&pageSize=1$/); assert.match(calls[1].url, /markets\/mkt_test\/onsite-participations\?pageNum=3/)
    assert.equal(JSON.parse(calls[7].options.body).expectedVersion, 4)
    for (const c of calls.filter(c => c.options.method === 'POST')) assert.ok(new Headers(c.options.headers).get('Idempotency-Key'))
    assert.equal(JSON.parse(calls.at(-2).options.body).businessPurposeCode, 'ONSITE_EVIDENCE')
    assert.ok(calls.at(-1).options.body instanceof FormData)
    assert.equal(calls.at(-3).options.cache, 'no-store'); assert.equal(calls.at(-3).options.responseType, 'blob')
    assert.throws(() => api.commandOnsite('ons_test', 'unknown', {})); assert.throws(() => api.commandRectification('rect_test', 'unknown', {}))
    await assert.rejects(() => rawRequest('/denied'), e => e.status === 422 && e.message === '现场门禁未满足' && e.requestId === 'req_denied')
  } finally { globalThis.fetch = network }
})
