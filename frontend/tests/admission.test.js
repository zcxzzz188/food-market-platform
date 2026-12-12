import assert from 'node:assert/strict'
import { test } from 'node:test'
import { applicationStates, terminalApplication, admissionBlocked, dualCertificationUsable, canDecideApplication, activityMaterialCodes, canSubmitSpecial } from '../src/shared/admission.js'
import { createApplication, listApplications, getApplication, getApplicationHistory, commandApplication, uploadActivityFile, downloadActivityFile } from '../src/api/admission.js'

globalThis.window = { crypto: globalThis.crypto }
test('决定后重审清除重审标记仍可作专项；当前决定、失效与非活动角色不能作专项', () => {
  const app = { statusCode: 'DECIDED', reassessmentCode: 'CLEAR', merchantTypeCode: 'FOOD_STALL', specialRequired: true, reviewAccepted: true, decisions: [{ effectStatusCode: 'REVIEWING' }] }
  assert.equal(canSubmitSpecial(app, 'ORGANIZER_STAFF', true), true)
  for (const role of ['PLATFORM_ADMIN', 'PLATFORM_CERT_REVIEWER', 'FOOD_MERCHANT']) assert.equal(canSubmitSpecial(app, role, true), false)
  assert.equal(canSubmitSpecial(app, 'ORGANIZER_STAFF', false), false)
  for (const change of [{ decisions: [{ effectStatusCode: 'CURRENT' }] }, { reassessmentCode: 'CERTIFICATION_INVALID' }, { statusCode: 'WITHDRAWN' }, { merchantTypeCode: 'FIXED_FOOD_MERCHANT' }, { reviewAccepted: false }, { specialRequired: false }]) assert.equal(canSubmitSpecial({ ...app, ...change }, 'ORGANIZER_STAFF', true), false)
})
test('申请门禁分别判断双认证，暂停与恢复确认不自动放行', () => {
  assert.equal(dualCertificationUsable({ subjectUsable: true, qualificationUsable: false }), false)
  assert.equal(dualCertificationUsable({ subjectUsable: false, qualificationUsable: true }), false)
  assert.equal(dualCertificationUsable({ subjectUsable: true, qualificationUsable: true }), true)
  for (const statusCode of ['PAUSED_CERTIFICATION', 'WAITING_MERCHANT_CONFIRMATION', 'PAUSED_ORGANIZER', 'WITHDRAWN', 'ENDED_ACTIVITY']) assert.equal(admissionBlocked({ statusCode }), true)
  assert.equal(terminalApplication({ statusCode: 'DECIDED' }), false)
  assert.ok(applicationStates.REVIEW_REQUIRED)
})
test('决定须角色、最新检查和已成立复核；平台角色及当前已决定不得重复作结论', () => {
  const app = { statusCode: 'READY', reassessmentCode: 'CLEAR', reviewAccepted: true, decisions: [] }
  for (const role of ['PLATFORM_ADMIN', 'PLATFORM_CERT_REVIEWER', 'FOOD_MERCHANT']) assert.equal(canDecideApplication(app, role, true), false)
  assert.equal(canDecideApplication(app, 'ORGANIZER_STAFF', false), false)
  assert.equal(canDecideApplication(app, 'ORGANIZER_STAFF', true), true)
  assert.equal(canDecideApplication({ ...app, reassessmentCode: 'CERTIFICATION_INVALID' }, 'ORGANIZER_STAFF', true), false)
  assert.equal(canDecideApplication({ ...app, statusCode: 'DECIDED', decisions: [{ effectStatusCode: 'CURRENT' }] }, 'ORGANIZER_STAFF', true), false)
})
test('条件材料区分固定商户与摊贩；健康摘要仅按活动条件收取', () => {
  assert.deepEqual(activityMaterialCodes({ merchantTypeCode: 'FOOD_STALL', currentActivityBasis: { materialCodes: ['MAT-ACT-003', 'MAT-ACT-006'] } }), ['MAT-ACT-005', 'MAT-ACT-006'])
  assert.deepEqual(activityMaterialCodes({ merchantTypeCode: 'FIXED_FOOD_MERCHANT', currentActivityBasis: { materialCodes: [] } }), ['MAT-ACT-004'])
})
test('Slice 3 请求自检：页码、版本、幂等、Result 与活动文件用途', async () => {
  const network = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    return options.responseType === 'blob' ? new Response('file') : new Response(JSON.stringify({ code: 200, msg: '成功', data: { fileRef: 'obj_test' } }), { headers: { 'X-Request-Id': 'req_test' } })
  }
  try {
    await listApplications(null, { pageNum: 2, pageSize: 1, statusCode: 'SUBMITTED' })
    await listApplications('mkt_test', { pageNum: 1 })
    await createApplication('mkt_test'); await getApplication('app_test'); await getApplicationHistory('app_test', { pageNum: 3 })
    await commandApplication('app_test', 'decisions', { expectedVersion: 4, conclusionCode: 'DENY', reasonSummary: '虚构核对' })
    await uploadActivityFile(new File(['fictional'], 'fictional.png', { type: 'image/png' }))
    await downloadActivityFile('app_test', 'mat_test', 'obj_test')
    assert.match(calls[0].url, /pageNum=2&pageSize=1&statusCode=SUBMITTED$/)
    assert.match(calls[1].url, /markets\/mkt_test\/applications\?/)
    assert.equal(JSON.parse(calls[5].options.body).expectedVersion, 4)
    for (const call of calls.filter(c => c.options.method === 'POST')) assert.ok(new Headers(call.options.headers).get('Idempotency-Key'))
    assert.equal(JSON.parse(calls[6].options.body).businessPurposeCode, 'ACTIVITY_ADMISSION_MATERIAL')
    assert.ok(calls[7].options.body instanceof FormData)
    assert.equal(calls[8].options.responseType, 'blob')
    assert.throws(() => commandApplication('app_test', 'unknown', {}))
  } finally { globalThis.fetch = network }
})
