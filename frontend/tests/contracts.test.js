import assert from 'node:assert/strict'
import { test } from 'node:test'
import { pageQuery } from '../src/api/query.js'
import { ApiError, rawRequest, request, setAccessToken } from '../src/api/http.js'
import { logout as logoutRequest } from '../src/api/auth.js'
import { listMembers } from '../src/api/organization.js'
import { listNotifications, listTodos, markNotificationRead } from '../src/api/notice.js'
import { getMemberHistory, getAuthorizationHistory, getReviewerHistory } from '../src/api/audit.js'
import { errorText, formatDate, neutralNotFound } from '../src/shared/view.js'
import { lifecycleCommands } from '../src/shared/market.js'
import { aiDisposition } from '../src/shared/ai.js'
import { canReviewCertification, certificationMaterials, resolveOnboardingProgress, submissionKinds } from '../src/shared/certification.js'
import { assignMerchantWorkbench, completeMerchantRegistration, correctAiAssistance, getMerchantCertifications, getMerchantCertificationSummary, getMerchantReviewWorkbench, listMerchants, ocrPrefillOnboarding, readMerchantCertificationFile, reportWorkbenchDispute, submitMerchantCertification, submitMerchantOnboarding, submitWorkbenchDecisions, reviewMerchantCertification, uploadCertificationFile } from '../src/api/merchant.js'
import { acceptMyInvitation, changeMyPassword, createManagedAccount, createOrganizer, createOrganizerInvitation, listMyInvitations, listOrganizerInvitations } from '../src/api/governance.js'

globalThis.window = { crypto: globalThis.crypto }
test('AI 人工纠正使用实际版本、JSON 字符串与幂等头；旧版本错误保留请求编号且不重试', async () => {
  const network = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    return new Response(JSON.stringify({ code: 409001, msg: '版本冲突', data: null }), { status: 409, headers: { 'X-Request-Id': 'req_correction' } })
  }
  try {
    await assert.rejects(() => correctAiAssistance('ai_test', { expectedVersion: 7, correctedResultJson: '{"source":"human"}', correctionReason: '人工核对' }), e => e.status === 409 && e.requestId === 'req_correction' && e.message === '版本冲突')
    assert.equal(calls.length, 1)
    assert.equal(calls[0].url, '/api/v1/ai-tasks/ai_test/assistance-corrections')
    assert.ok(calls[0].options.headers.get('Idempotency-Key'))
    assert.deepEqual(JSON.parse(calls[0].options.body), { expectedVersion: 7, correctedResultJson: '{"source":"human"}', correctionReason: '人工核对' })
  } finally { globalThis.fetch = network }
})

test('条件收取：企业/个体二选一、授权按条件、摊贩不收身份证原件、经营资质摘要必有', () => {
  const codes = (...args) => certificationMaterials(...args).map((item) => item.code)
  assert.deepEqual(codes('FIXED_FOOD_MERCHANT', 'subject'), ['MAT-FS-001'])
  assert.deepEqual(codes('FIXED_FOOD_MERCHANT', 'subject', { individual: true, agencyProofRequired: true }), ['MAT-FS-003', 'MAT-FS-004'])
  assert.deepEqual(codes('FIXED_FOOD_MERCHANT', 'subject', { agencyProofRequired: true }), ['MAT-FS-001', 'MAT-FS-002'])
  assert.deepEqual(codes('FOOD_STALL', 'subject'), ['MAT-VS-001', 'MAT-VS-002', 'MAT-VQ-001'])
  assert.deepEqual(codes('FOOD_STALL', 'subject', { agencyProofRequired: true }), ['MAT-VS-001', 'MAT-VS-002', 'MAT-VQ-001', 'MAT-VS-003'])
  assert.deepEqual(codes('FIXED_FOOD_MERCHANT', 'qualification', { licenseCodes: [] }), ['MAT-FQ-004'])
  assert.deepEqual(codes('FIXED_FOOD_MERCHANT', 'qualification', { licenseCodes: ['MAT-FQ-002'] }), ['MAT-FQ-002', 'MAT-FQ-004'])
  assert.deepEqual(codes('FOOD_STALL', 'qualification'), ['MAT-VQ-001', 'MAT-VQ-002', 'MAT-VQ-003'])
  assert.equal(certificationMaterials('FOOD_STALL', 'subject').filter((item) => item.file).length, 1)
  assert.throws(() => certificationMaterials('UNKNOWN', 'subject'))
})

test('办理入口保留首次、补正、正常更新与重新认证的分别表达', () => {
  assert.deepEqual(submissionKinds(null), ['FIRST'])
  assert.deepEqual(submissionKinds({ processStatusCode: 'IN_REVIEW' }), [])
  assert.deepEqual(submissionKinds({ processStatusCode: 'CORRECTION_REQUIRED' }), ['CORRECTION'])
  assert.deepEqual(submissionKinds({ processStatusCode: 'CLOSED', currentEffectStatusCode: 'APPROVED_VALID' }), ['NORMAL_UPDATE'])
  assert.deepEqual(submissionKinds({ processStatusCode: 'CLOSED', currentEffectStatusCode: 'INVALIDATED' }), ['REAUTHENTICATION'])
  assert.equal(canReviewCertification(null), false)
  assert.equal(canReviewCertification({ processStatusCode: 'IN_REVIEW' }), true)
  assert.equal(canReviewCertification({ processStatusCode: 'CLOSED', subjectApplicabilityGateCode: 'CLEAR' }), false)
  assert.equal(canReviewCertification({ processStatusCode: 'CLOSED', subjectApplicabilityGateCode: 'SUBJECT_RECHECK_REQUIRED' }), true)
  assert.equal(canReviewCertification({ processStatusCode: 'IN_REVIEW', subjectApplicabilityGateCode: 'SUBJECT_INVALID_SUSPENDED' }), false)
})

test('商户新接口、显式 agencyProofRequired 与 SHA-256/multipart 上传遵循 Java 契约（请求自检）', async () => {
  const network = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    return new Response(JSON.stringify({ code: 200, msg: '成功', data: { fileRef: 'obj_test' } }), { headers: { 'X-Request-Id': 'req_contract' } })
  }
  try {
    setAccessToken('contract-token')
    await getMerchantCertifications('mer_test')
    await getMerchantCertificationSummary('mer_test')
    await completeMerchantRegistration('mer_test', { expectedVersion: 0, reasonSummary: '人工确认' })
    await submitMerchantCertification('mer_test', 'subject', { processKindCode: 'FIRST', agencyProofRequired: false, materials: [] })
    await reviewMerchantCertification('scert_test', { expectedVersion: 1, conclusionCode: 'APPROVED', reasonSummary: '人工结论' })
    const file = new File(['abc'], 'sample.png', { type: 'image/png' })
    await uploadCertificationFile(file)
    assert.deepEqual(calls.map((call) => call.url), ['/api/v1/merchants/mer_test/certifications/current', '/api/v1/merchants/mer_test/certification-summary', '/api/v1/merchants/mer_test/registration-completion', '/api/v1/merchants/mer_test/subject-certifications/submissions', '/api/v1/certification-submissions/scert_test/reviews', '/api/v1/files/upload-intents', '/api/v1/files/obj_test/complete'])
    assert.equal(JSON.parse(calls[3].options.body).agencyProofRequired, false)
    assert.equal(JSON.parse(calls[5].options.body).objectSha256, 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad')
    assert.equal(JSON.parse(calls[5].options.body).objectSizeBytes, 3)
    assert.equal(calls[6].options.body.get('file').name, 'sample.png')
    assert.equal(calls[6].options.headers.has('Content-Type'), false)
    assert.ok(calls.slice(2).every((call) => call.options.headers.has('Idempotency-Key')))
    assert.equal(calls[0].options.cache, 'no-store')
    const count = calls.length
    await assert.rejects(() => uploadCertificationFile(new File(['bad'], 'test.txt', { type: 'text/plain' })))
    await assert.rejects(() => uploadCertificationFile(null))
    assert.equal(calls.length, count)
    await assert.rejects(() => submitMerchantCertification('mer_test', 'activity', {}))
  } finally { globalThis.fetch = network; setAccessToken(null) }
})

test('Java 不带时区的 UTC 响应与显式 UTC 时间显示一致', () => {
  assert.equal(formatDate('2026-12-02T04:00:00'), formatDate('2026-12-02T04:00:00Z'))
  assert.equal(formatDate('not-a-date'), 'not-a-date')
})

test('AI 失败、超时、低置信度、冲突和本地降级均转人工，成功候选也不是认证结论', () => {
  for (const taskStatusCode of ['FAILED', 'TIMEOUT', 'TIMED_OUT', 'LOW_CONFIDENCE', 'UNRECOGNIZED', 'CONFLICT']) assert.equal(aiDisposition({ taskStatusCode }), '转人工处理')
  assert.equal(aiDisposition({ providerCode: 'LOCAL_UNVERIFIED_FALLBACK', confidence: 1 }), '转人工处理')
  assert.equal(aiDisposition({ taskStatusCode: 'EXTRACTED', unverified: true }), '转人工处理')
  assert.equal(aiDisposition({ taskStatusCode: 'EXTRACTED', unofficialSimulation: true }), '转人工处理')
  assert.match(aiDisposition({ taskStatusCode: 'EXTRACTED' }), /不等于认证结论/)
  assert.match(aiDisposition({ taskStatusCode: 'EXTRACTED', confidence: 0.1 }), /转人工/)
  assert.match(aiDisposition({ taskStatusCode: 'CORRECTED' }), /仍需人工认证结论/)
})

test('页码查询保留 false 和筛选，省略空值，不发送旧游标参数', () => {
  const params = new URLSearchParams(pageQuery({ pageNum: 2, pageSize: 1, unread: false, action: 'MEMBER_GRANTED', from: '', to: null }))
  assert.deepEqual(Object.fromEntries(params), { pageNum: '2', pageSize: '1', unread: 'false', action: 'MEMBER_GRANTED' })
})

test('请求按 Result 解包，错误取 msg 和响应头，multipart 不强设 JSON，公开请求不带 Token', async () => {
  const originalFetch = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    return new Response(JSON.stringify({ code: 200, msg: '操作成功', data: { records: [], pageNum: 2, pageSize: 1, total: 0, pages: 0 } }), { headers: { 'X-Request-Id': 'req_test' } })
  }
  try {
    setAccessToken('test-token')
    const data = await listMembers('org_test', { pageNum: 2, pageSize: 1 })
    assert.deepEqual(data.records, [])
    await listNotifications({ unread: false })
    await listTodos({ state: 'PENDING' })
    await getMemberHistory('org_test', 'mem_test', { action: 'MEMBER_GRANTED' })
    await getAuthorizationHistory('mkt_test', 'authz_test')
    await getReviewerHistory('mkt_test', 'ra_test')
    for (const call of calls) {
      const params = new URL(call.url, 'http://localhost').searchParams
      assert.ok(params.has('pageNum') && params.has('pageSize'))
      assert.ok(!params.has('page[after]') && !params.has('page[size]'))
      assert.equal(call.options.headers.get('Authorization'), 'Bearer test-token')
    }
    await rawRequest('/upload', { method: 'POST', body: new FormData() })
    assert.equal(calls.at(-1).options.headers.get('Content-Type'), null)
    await request('/public/markets', { auth: false })
    assert.equal(calls.at(-1).options.headers.get('Authorization'), null)
    globalThis.fetch = async () => new Response(JSON.stringify({ code: 400002, msg: '请使用页码分页。', data: null }), { status: 400, headers: { 'X-Request-Id': 'req_400' } })
    await assert.rejects(rawRequest('/invalid'), (error) => {
      assert.ok(error instanceof ApiError)
      assert.equal(error.message, '请使用页码分页。')
      assert.equal(error.requestId, 'req_400')
      assert.match(errorText(error), /req_400/)
      return true
    })
    globalThis.fetch = async () => new Response(JSON.stringify({ code: 200, msg: '操作成功', data: null }))
    assert.equal((await rawRequest('/empty')).data, null)
    globalThis.fetch = async () => new Response('private-original', { headers: { 'Content-Type': 'application/pdf' } })
    assert.equal(await (await request('/material', { responseType: 'blob' })).data.text(), 'private-original')
  } finally {
    globalThis.fetch = originalFetch
    setAccessToken(null)
  }
})

test('三轴不合并，按钮仅对应 Java 已有命令，结束态没有后续生命周期动作', () => {
  const names = (lifecycleStatus, applicationStatus) => lifecycleCommands({ lifecycleStatus, applicationStatus }).map(([name]) => name)
  assert.deepEqual(names('CREATED_NOT_OPEN', 'NOT_OPEN'), ['application-open', 'cancel'])
  assert.deepEqual(names('CREATED_NOT_OPEN', 'OPEN'), ['application-stop', 'cancel'])
  assert.deepEqual(names('CREATED_NOT_OPEN', 'STOPPED'), ['application-open', 'ready-to-start', 'cancel'])
  assert.deepEqual(names('WAITING_TO_START', 'STOPPED'), ['start', 'cancel'])
  assert.deepEqual(names('STARTED', 'STOPPED'), ['fact-end', 'terminate'])
  for (const status of ['FACT_ENDED', 'CANCELED', 'TERMINATED']) assert.deepEqual(names(status, 'STOPPED'), [])
  assert.ok(neutralNotFound({ body: { code: 404001 } }))
})

test('退出请求不携带可能过期的 Access Bearer，仅凭 Refresh Cookie、X-CSRF-Token 与幂等头提交', async () => {
  const originalFetch = globalThis.fetch
  const originalDocument = globalThis.document
  const calls = []
  globalThis.document = { cookie: 'csrf_token=csrf_demo_value' }
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    return new Response(null, { status: 204, headers: { 'Idempotency-Replayed': 'false' } })
  }
  try {
    setAccessToken('expired-access-token')
    const result = await logoutRequest()
    assert.equal(result.status, 204)
    assert.equal(calls.length, 1)
    assert.equal(calls[0].url, '/api/v1/auth/logout')
    assert.equal(calls[0].options.headers.get('Authorization'), null)
    assert.equal(calls[0].options.headers.get('X-CSRF-Token'), 'csrf_demo_value')
    assert.ok(calls[0].options.headers.get('Idempotency-Key'))
  } finally {
    globalThis.fetch = originalFetch
    globalThis.document = originalDocument
    setAccessToken(null)
  }
})

test('受保护接口返回 401 后读取 CSRF Cookie 透明续期并重放原请求', async () => {
  const originalFetch = globalThis.fetch
  const originalDocument = globalThis.document
  const calls = []
  globalThis.document = { cookie: 'csrf_token=csrf_refresh_value' }
  globalThis.fetch = async (url, options) => {
    calls.push({ url, auth: options.headers.get('Authorization'), csrf: options.headers.get('X-CSRF-Token') })
    if (url === '/api/v1/me/context' && calls.length === 1) {
      return new Response(JSON.stringify({ code: 401001, msg: '身份验证失败。', data: null }), { status: 401 })
    }
    if (url === '/api/v1/auth/refresh') {
      return new Response(JSON.stringify({ code: 200, msg: '成功', data: { accessToken: 'fresh-access-token', context: { role: 'PLATFORM_ADMIN' } } }), { status: 200 })
    }
    return new Response(JSON.stringify({ code: 200, msg: '成功', data: { role: 'PLATFORM_ADMIN' } }), { status: 200 })
  }
  try {
    setAccessToken('expired-access-token')
    const res = await request('/me/context')
    assert.equal(res.data.role, 'PLATFORM_ADMIN')
    assert.equal(calls.length, 3)
    assert.equal(calls[0].auth, 'Bearer expired-access-token')
    assert.equal(calls[1].url, '/api/v1/auth/refresh')
    assert.equal(calls[1].auth, null)
    assert.equal(calls[1].csrf, 'csrf_refresh_value')
    assert.equal(calls[2].auth, 'Bearer fresh-access-token')
  } finally {
    globalThis.fetch = originalFetch
    globalThis.document = originalDocument
    setAccessToken(null)
  }
})

test('商户列表、证照原件受控读取与通知标记已读遵循最新 API 契约', async () => {
  const originalFetch = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    if (url.includes('/certifications/files/')) {
      return new Response('png-bytes', { status: 200, headers: { 'Content-Type': 'image/png', 'Cache-Control': 'no-store' } })
    }
    if (url.endsWith('/read')) {
      return new Response(JSON.stringify({ code: 200, msg: '成功', data: { notificationRef: 'notif_test', readAt: '2026-12-07T08:00:00Z' } }), { status: 200 })
    }
    return new Response(JSON.stringify({ code: 200, msg: '成功', data: { records: [], total: 0, pageNum: 1, pageSize: 10, pages: 0 } }), { status: 200 })
  }
  try {
    setAccessToken('closure-token')
    const merchants = await listMerchants({ pageNum: 1, pageSize: 10, registrationStatusCode: 'IN_PROGRESS' })
    assert.deepEqual(merchants.records, [])
    const blob = await readMerchantCertificationFile('mer_test', 'obj_test')
    assert.equal(await blob.text(), 'png-bytes')
    const updatedNotice = await markNotificationRead('notif_test')
    assert.equal(updatedNotice.notificationRef, 'notif_test')
    assert.ok(updatedNotice.readAt)

    assert.equal(calls[0].url, '/api/v1/merchants?pageNum=1&pageSize=10&registrationStatusCode=IN_PROGRESS')
    assert.equal(calls[0].options.cache, 'no-store')
    assert.equal(calls[1].url, '/api/v1/merchants/mer_test/certifications/files/obj_test')
    assert.equal(calls[1].options.cache, 'no-store')
    assert.equal(calls[2].url, '/api/v1/me/notifications/notif_test/read')
    assert.equal(calls[2].options.method, 'POST')
  } finally {
    globalThis.fetch = originalFetch
    setAccessToken(null)
  }
})

test('R-01 账号治理与 R-04 邀请发现前端 API 契约遵循冻结路径与幂等头', async () => {
  const originalFetch = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    return new Response(JSON.stringify({ code: 200, msg: '操作成功', data: { records: [] } }), {
      status: 200,
      headers: { 'X-Request-Id': 'req_gov', 'Idempotency-Replayed': 'false' },
    })
  }
  try {
    setAccessToken('gov-token')
    await changeMyPassword({ currentPassword: 'old', newPassword: 'NewStrong#123' })
    await createManagedAccount({ loginIdentifier: 'staff_x', initialPassword: 'InitStrong#123', roleCode: 'ORGANIZER_STAFF', organizerRef: null })
    await createOrganizer({ displayName: '新主办方', adminAccountRef: 'acct_0123456789abcdef0123456789abcdef' })
    await createOrganizerInvitation('org_0123456789abcdef0123456789abcdef', { targetLoginIdentifier: 'staff_x', expiresInSeconds: 3600 })
    await listOrganizerInvitations('org_0123456789abcdef0123456789abcdef', { pageNum: 1, pageSize: 10 })
    await listMyInvitations({ pageNum: 1, pageSize: 10 })
    await acceptMyInvitation({ inviteCode: 'invc_0123456789abcdef0123456789abcdef', invitationRef: null })

    assert.deepEqual(calls.map((c) => c.url), [
      '/api/v1/me/password',
      '/api/v1/admin/accounts',
      '/api/v1/organizers',
      '/api/v1/organizers/org_0123456789abcdef0123456789abcdef/invitations',
      '/api/v1/organizers/org_0123456789abcdef0123456789abcdef/invitations?pageNum=1&pageSize=10',
      '/api/v1/me/invitations?pageNum=1&pageSize=10',
      '/api/v1/me/invitations/accept',
    ])
    for (const idx of [1, 2, 3, 6]) {
      assert.ok(calls[idx].options.headers.get('Idempotency-Key'))
    }
  } finally {
    globalThis.fetch = originalFetch
    setAccessToken(null)
  }
})

test('T135 入驻引导准确区分未建档、单项补正、归属争议与双认证可用状态', () => {
  const step1 = resolveOnboardingProgress(null)
  assert.equal(step1.ready, false)
  assert.equal(step1.stepIndex, 1)
  assert.equal(step1.actionRoute, '/merchant-certifications')

  const partial = resolveOnboardingProgress({
    merchantRef: 'mer_0123456789abcdef0123456789abcdef',
    merchantTypeCode: 'FIXED_FOOD_MERCHANT',
    registrationIdentitySummary: '西湖茶食铺',
    registrationStatusCode: 'REGISTRATION_COMPLETED',
    subjectUsable: true,
    qualificationUsable: false,
    subject: { currentEffectStatusCode: 'APPROVED_VALID', processStatusCode: 'CLOSED' },
    qualification: {
      currentEffectStatusCode: 'NOT_SUBMITTED',
      processStatusCode: 'CORRECTION_REQUIRED',
      decisionReason: '食品经营许可证模糊',
      correctionScope: '重传清晰原件',
      rectificationDueAt: '2026-12-20T00:00:00Z',
    },
  })
  assert.equal(partial.ready, false)
  assert.equal(partial.stepIndex, 2)
  assert.equal(partial.corrections.length, 1)
  assert.equal(partial.corrections[0].stage, 'qualification')
  assert.match(partial.actionLabel, /补正/)

  const disputed = resolveOnboardingProgress({
    merchantRef: 'mer_0123456789abcdef0123456789abcdef',
    merchantTypeCode: 'FIXED_FOOD_MERCHANT',
    registrationIdentitySummary: '争议主体',
    registrationStatusCode: 'IDENTITY_OWNERSHIP_DISPUTED',
    subjectUsable: false,
    qualificationUsable: false,
  })
  assert.equal(disputed.ready, false)
  assert.match(disputed.handler, /平台管理员/)

  const ready = resolveOnboardingProgress({
    merchantRef: 'mer_0123456789abcdef0123456789abcdef',
    merchantTypeCode: 'FIXED_FOOD_MERCHANT',
    registrationIdentitySummary: '合规美食坊',
    registrationStatusCode: 'REGISTRATION_COMPLETED',
    subjectUsable: true,
    qualificationUsable: true,
  })
  assert.equal(ready.ready, true)
  assert.equal(ready.stepIndex, 3)
  assert.equal(ready.actionRoute, '/activity-applications')
})

test('T135 一站式入驻、OCR 预填与审核员高效审单台 API 契约遵循路径与幂等头', async () => {
  const originalFetch = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    return new Response(JSON.stringify({ code: 200, msg: '操作成功', data: { ok: true } }), {
      status: 200,
      headers: { 'X-Request-Id': 'req_t135' },
    })
  }
  try {
    setAccessToken('t135-token')
    await ocrPrefillOnboarding({ fileRef: 'obj_0123456789abcdef0123456789abcdef', certificateType: 'BUSINESS_LICENSE' })
    await submitMerchantOnboarding({ merchantTypeCode: 'FIXED_FOOD_MERCHANT', identitySummary: '测试店' })
    await getMerchantReviewWorkbench('mer_0123456789abcdef0123456789abcdef')
    await submitWorkbenchDecisions('mer_0123456789abcdef0123456789abcdef', { subjectDecision: { expectedVersion: 0, conclusionCode: 'APPROVED', reasonSummary: '通过' } })
    await assignMerchantWorkbench('mer_0123456789abcdef0123456789abcdef', { reasonSummary: '认领' })
    await reportWorkbenchDispute('mer_0123456789abcdef0123456789abcdef', { expectedVersion: 0, disputeKind: 'OWNERSHIP_DISPUTE', reasonSummary: '疑似冒用' })

    assert.deepEqual(calls.map(c => c.url), [
      '/api/v1/merchants/onboarding/ocr-prefill',
      '/api/v1/merchants/onboarding/submissions',
      '/api/v1/merchants/mer_0123456789abcdef0123456789abcdef/review-workbench',
      '/api/v1/merchants/mer_0123456789abcdef0123456789abcdef/review-workbench/decisions',
      '/api/v1/merchants/mer_0123456789abcdef0123456789abcdef/review-workbench/assign',
      '/api/v1/merchants/mer_0123456789abcdef0123456789abcdef/review-workbench/report-dispute',
    ])
    for (const idx of [1, 3, 4, 5]) {
      assert.ok(calls[idx].options.headers.get('Idempotency-Key'))
    }
    assert.equal(calls[2].options.cache, 'no-store')
  } finally {
    globalThis.fetch = originalFetch
    setAccessToken(null)
  }
})
