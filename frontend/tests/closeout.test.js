import assert from 'node:assert/strict'
import { test } from 'node:test'
import { criticalCount, canCheckCompletion, canComplete, canArchive, canConfirmPublication, canPublish, canMerchantWithdrawPublication, parseSnapshot } from '../src/shared/closeout.js'
import * as api from '../src/api/closeout.js'
import { getInviteLanding, listRecruitingMarkets, regenerateMarketInviteLink } from '../src/api/market.js'
import { rawRequest, setAccessToken } from '../src/api/http.js'

globalThis.window = { crypto: globalThis.crypto, location: { hash: '' }, addEventListener() {} }
const market = { lifecycleStatus: 'FACT_ENDED', publicStatus: 'PUBLISHED' }
const check = { openRectifications: 0, unhandledInspections: 0, pendingAttendance: 0 }
const state = { stateCode: 'END_CHECKING', latestCheck: check }
test('A 三项独立拦正常完成；只有已保存的零异常检查才能形成正常完成', () => {
  assert.equal(canComplete(state, market, 'ORGANIZER_ADMIN'), true)
  for (const key of Object.keys(check)) {
    const bad = { ...state, latestCheck: { ...check, [key]: 1 } }
    assert.equal(criticalCount(bad.latestCheck), 1); assert.equal(canComplete(bad, market, 'ORGANIZER_ADMIN'), false)
    assert.equal(canArchive(bad, market, 'ORGANIZER_ADMIN'), true)
  }
  assert.equal(canComplete({ stateCode: 'PROCESSING' }, market, 'ORGANIZER_ADMIN'), false)
  assert.equal(canArchive(state, market, 'ORGANIZER_ADMIN'), false)
  assert.equal(canCheckCompletion(state, { lifecycleStatus: 'STARTED' }, 'ORGANIZER_ADMIN'), false)
})
test('最小归档与正常完成均不可覆写，平台、商户及工作人员没有完成入口', () => {
  for (const stateCode of ['MINIMAL_ARCHIVED', 'NORMAL_COMPLETED']) {
    const final = { ...state, stateCode }
    assert.equal(canCheckCompletion(final, market, 'ORGANIZER_ADMIN'), false)
    assert.equal(canComplete(final, market, 'ORGANIZER_ADMIN'), false)
    assert.equal(canArchive(final, market, 'ORGANIZER_ADMIN'), false)
  }
  for (const role of ['FOOD_MERCHANT', 'ORGANIZER_STAFF', 'PLATFORM_ADMIN', 'PLATFORM_CERT_REVIEWER']) assert.equal(canCheckCompletion(state, market, role), false)
})
test('旧阶段默认下线不能确认或发布；含商户字段必须本人确认后由管理员发布', () => {
  const p = { stateCode: 'PENDING', merchantDisplayName: '虚构商户', merchantConfirmed: false }
  assert.equal(canConfirmPublication(p, 'FOOD_MERCHANT'), true); assert.equal(canConfirmPublication(p, 'ORGANIZER_ADMIN'), false)
  assert.equal(canPublish(p, 'ORGANIZER_ADMIN', market), false)
  assert.equal(canPublish({ ...p, merchantConfirmed: true }, 'ORGANIZER_ADMIN', market), true)
  assert.equal(canPublish({ ...p, merchantDisplayName: null }, 'ORGANIZER_ADMIN', market), true)
  for (const stateCode of ['ENDED_OFFLINE', 'WITHDRAWN', 'PUBLISHED']) {
    assert.equal(canPublish({ ...p, stateCode, merchantConfirmed: true }, 'ORGANIZER_ADMIN', market), false)
    assert.equal(canConfirmPublication({ ...p, stateCode }, 'FOOD_MERCHANT'), false)
  }
  assert.equal(canPublish({ ...p, merchantConfirmed: true }, 'FOOD_MERCHANT', market), false)
  assert.equal(canPublish({ ...p, merchantConfirmed: true }, 'ORGANIZER_ADMIN', { publicStatus: 'WITHDRAWN' }), false)
  assert.equal(parseSnapshot('malformed'), null); assert.equal(parseSnapshot('[]'), null)
  assert.equal(parseSnapshot('{"merchantConfirmed":true}').merchantConfirmed, true)
})
test('全部完成/公开接口复用分页、真实版本和幂等；游客请求不带授权，错误保留 msg 和请求编号', async () => {
  const network = globalThis.fetch, calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    if (url.endsWith('/denied')) return new Response(JSON.stringify({ code: 422040, msg: '存在未关闭关键异常' }), { status: 422, headers: { 'X-Request-Id': 'req_closeout' } })
    return new Response(JSON.stringify({ code: 200, msg: '成功', data: {} }))
  }
  try {
    setAccessToken('test-token')
    await api.getCompletion('mkt_test')
    for (const command of ['end-checks', 'normal-completions', 'minimal-archives']) await api.commandCompletion('mkt_test', command, { expectedVersion: 7, reasonSummary: '虚构人工核对' })
    await api.getEndChecks('mkt_test', { pageNum: 2, pageSize: 1 })
    await api.getParticipationPublication('ons_test'); await api.proposePublication('ons_test', { expectedVersion: 2 })
    await api.confirmPublication('pub_test', { expectedVersion: 3 }); await api.decidePublication('pub_test', { expectedVersion: 4, actionCode: 'PUBLISH' })
    await api.getPublicationHistory('pub_test', { pageNum: 3, pageSize: 2 }); await api.listPublicParticipations('mkt_test', { pageNum: 2, pageSize: 1 })
    assert.match(calls[4].url, /pageNum=2&pageSize=1$/); assert.match(calls[9].url, /pageNum=3&pageSize=2$/)
    assert.equal(JSON.parse(calls[1].options.body).expectedVersion, 7)
    for (const c of calls.filter(c => c.options.method === 'POST')) assert.ok(new Headers(c.options.headers).get('Idempotency-Key'))
    assert.equal(new Headers(calls.at(-1).options.headers).has('Authorization'), false)
    assert.equal(calls.at(-1).options.cache, 'no-store')
    await assert.rejects(() => rawRequest('/denied'), e => e.status === 422 && e.message === '存在未关闭关键异常' && e.requestId === 'req_closeout')
    assert.throws(() => api.commandCompletion('mkt_test', 'reopen', {}))
  } finally { globalThis.fetch = network; setAccessToken(null) }
})
test('完成页路由支持指定市集与管理员入口，不覆盖现场与活动申请路由', async () => {
  const { resolveRoute } = await import('../src/router/index.js')
  assert.deepEqual(resolveRoute('/markets/mkt_test/completion'), { name: 'closeout', marketRef: 'mkt_test' })
  assert.deepEqual(resolveRoute('/market-closeout'), { name: 'closeout' })
  assert.equal(resolveRoute('/onsite-participations/ons_test').name, 'onsite')
  assert.equal(resolveRoute('/activity-applications/app_test').name, 'activity-applications')
  assert.deepEqual(resolveRoute('/recruitment/markets'), { name: 'recruiting-markets' })
  assert.deepEqual(resolveRoute('/recruitment/invite/minv_0123456789abcdef0123456789abcdef'), {
    name: 'invite-landing',
    inviteToken: 'minv_0123456789abcdef0123456789abcdef',
  })
  assert.deepEqual(resolveRoute('/login?redirect=%2Frecruitment%2Finvite%2Fminv_test'), {
    name: 'login',
    redirect: '/recruitment/invite/minv_test',
  })
})
test('P-03 与 P-08 新增接口契约、商户单点撤回权限与幂等头', async () => {
  assert.equal(canMerchantWithdrawPublication({ stateCode: 'PUBLISHED' }, 'FOOD_MERCHANT'), true)
  assert.equal(canMerchantWithdrawPublication({ stateCode: 'PENDING' }, 'FOOD_MERCHANT'), true)
  assert.equal(canMerchantWithdrawPublication({ stateCode: 'WITHDRAWN' }, 'FOOD_MERCHANT'), false)
  assert.equal(canMerchantWithdrawPublication({ stateCode: 'PUBLISHED' }, 'ORGANIZER_ADMIN'), false)
  const network = globalThis.fetch, calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    return new Response(JSON.stringify({ code: 200, msg: '成功', data: {} }))
  }
  try {
    setAccessToken('test-token')
    await listRecruitingMarkets({ regionCode: 'JINHUA_JINDONG', minRemainingSlots: 1, allowedMerchantType: 'FOOD_STALL' })
    await getInviteLanding('minv_test', { auth: false })
    await regenerateMarketInviteLink('mkt_test')
    await api.getBatchPublicationPreview('mkt_test')
    await api.batchPublishPublications('mkt_test', { onsiteRefs: ['ons_test'], basisSummary: '批量发布' })
    await api.merchantWithdrawPublication('pub_test', { expectedVersion: 1, reasonSummary: '商户单点撤回' })
    await api.merchantWithdrawApplicationConsent('app_test', { reasonSummary: '撤回授权' })
    assert.match(calls[0].url, /\/recruitment\/markets\?.*regionCode=JINHUA_JINDONG.*minRemainingSlots=1.*allowedMerchantType=FOOD_STALL/)
    assert.equal(calls[1].url, '/api/v1/public/recruitment/invites/minv_test')
    assert.equal(new Headers(calls[1].options.headers).has('Authorization'), false)
    assert.equal(calls[2].url, '/api/v1/markets/mkt_test/invite-link/regenerate')
    assert.equal(calls[3].url, '/api/v1/markets/mkt_test/publications/batch-preview')
    assert.equal(calls[4].url, '/api/v1/markets/mkt_test/publications/batch-publish')
    assert.equal(calls[5].url, '/api/v1/participation-publications/pub_test/merchant-withdrawals')
    assert.equal(calls[6].url, '/api/v1/applications/app_test/publication-consent/withdraw')
    for (const c of calls.filter(x => x.options.method === 'POST')) {
      assert.ok(new Headers(c.options.headers).get('Idempotency-Key'))
    }
  } finally { globalThis.fetch = network; setAccessToken(null) }
})
