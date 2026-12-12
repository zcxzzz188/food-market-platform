import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  buildCheckinCodeSvg,
  computeRelativeDeadline,
  formatCountdown,
  parseCheckinCode,
} from '../src/shared/onsite.js'
import {
  createMemoryQueueStorage,
  createOfflineId,
  enqueueOfflineTask,
  flushOfflineTasks,
  isNetworkError,
  listOfflineTasks,
  loadRosterSnapshot,
  saveRosterSnapshot,
  summarizeForeignOfflineTasks,
} from '../src/shared/onsiteOffline.js'

test('快捷相对时限按问题计算建议时间，并自动受活动闭市时间与管理员边界约束', () => {
  const base = new Date('2026-12-20T04:00:00Z')
  const h1 = computeRelativeDeadline('1H', {
    now: base,
    marketPlannedEndAt: '2026-12-20T12:00:00',
    policyLimitAt: null,
  })
  assert.equal(h1.date.toISOString(), '2026-12-20T05:00:00.000Z')
  assert.equal(h1.cappedBy, null)

  const cappedByAdmin = computeRelativeDeadline('2H', {
    now: base,
    marketPlannedEndAt: '2026-12-20T12:00:00',
    policyLimitAt: '2026-12-20T04:45:00',
  })
  assert.equal(cappedByAdmin.cappedBy, '管理员边界')
  assert.ok(cappedByAdmin.date <= new Date('2026-12-20T04:45:00Z'))

  const beforeClose = computeRelativeDeadline('BEFORE_CLOSE', {
    now: base,
    marketPlannedEndAt: '2026-12-20T10:00:00',
    policyLimitAt: null,
  })
  assert.equal(beforeClose.date.toISOString(), '2026-12-20T09:55:00.000Z')
})

test('入场定位码解析与倒计时计算准确，并生成无外部依赖 SVG 码', () => {
  assert.equal(parseCheckinCode('http://127.0.0.1:5173/#/onsite-participations/ons_0123456789abcdef0123456789abcdef'), 'ONS:ons_0123456789abcdef0123456789abcdef')
  assert.equal(parseCheckinCode('B01'), 'B01')
  const svg = buildCheckinCodeSvg('ONS:ons_0123456789abcdef0123456789abcdef')
  assert.match(svg, /^<svg .*<\/svg>$/)

  const urgent = formatCountdown('2026-12-20T04:25:00', new Date('2026-12-20T04:00:00Z'))
  assert.equal(urgent.urgent, true)
  assert.equal(urgent.overdue, false)
  assert.match(urgent.text, /剩余 25 分钟/)

  const overdue = formatCountdown('2026-12-20T03:40:00', new Date('2026-12-20T04:00:00Z'))
  assert.equal(overdue.overdue, true)
  assert.match(overdue.text, /已逾期 20 分钟/)
})

test('弱网离线暂存多图证据，恢复网络后按原幂等键补传并切为已送达（中途断网不重复传已成功照片）', async () => {
  const storage = createMemoryQueueStorage()
  const owner = { ownerAccountRef: 'acct_staff_01', ownerOrganizerRef: 'org_01', ownerRole: 'ORGANIZER_STAFF' }
  const queued = await enqueueOfflineTask({
    ...owner,
    kind: 'INSPECTION',
    marketRef: 'mkt_1',
    onsiteRef: 'ons_1',
    targetRef: 'ons_1',
    title: '离线巡查测试',
    payload: { outcomeCode: 'ABNORMAL', factsSummary: '离线拍图测试' },
    files: [
      { name: 'p1.png', type: 'image/png', blob: new Blob(['img1'], { type: 'image/png' }) },
      { name: 'p2.png', type: 'image/png', blob: new Blob(['img2'], { type: 'image/png' }) },
    ],
  }, storage)
  assert.equal(queued.status, 'PENDING_OFFLINE')
  assert.equal(queued.files[0].status, 'PENDING_UPLOAD')

  // 第一次补发：第 1 张上传成功，第 2 张模拟断网失败 -> 队列仍待发送且记住第 1 张 fileRef
  let uploadCalls = 0
  const firstRun = await flushOfflineTasks({
    currentAccountRef: owner.ownerAccountRef,
    currentOrganizerRef: owner.ownerOrganizerRef,
    storage,
    uploadFile: async () => {
      uploadCalls++
      if (uploadCalls === 2) throw new TypeError('Failed to fetch')
      return { fileRef: `obj_${uploadCalls}` }
    },
    executeTask: async () => ({ inspectionRef: 'insp_never' }),
  })
  assert.equal(firstRun.pending, 1)
  assert.equal(firstRun.delivered, 0)
  const mid = (await listOfflineTasks({ ...owner }, storage))[0]
  assert.equal(mid.status, 'PENDING_OFFLINE')
  assert.equal(mid.files[0].fileRef, 'obj_1')
  assert.equal(mid.files[1].fileRef, null)
  assert.equal(mid.attemptSubmitted, false)

  // 第二次补发：网络恢复 -> 跳过已传的第 1 张，只传第 2 张，再带固定 idempotencyKey 送达业务接口
  const receivedRefs = []
  let usedIdemKey = null
  const secondRun = await flushOfflineTasks({
    currentAccountRef: owner.ownerAccountRef,
    currentOrganizerRef: owner.ownerOrganizerRef,
    storage,
    uploadFile: async () => ({ fileRef: 'obj_2' }),
    preparePayload: async (task, refs) => ({ ...task.payload, expectedVersion: 3, fileRefs: refs }),
    executeTask: async (task) => {
      usedIdemKey = task.idempotencyKey
      receivedRefs.push(...task.payload.fileRefs)
      return { inspectionRef: 'insp_delivered_1' }
    },
  })
  assert.equal(secondRun.delivered, 1)
  assert.deepEqual(receivedRefs, ['obj_1', 'obj_2'])
  assert.equal(usedIdemKey, queued.idempotencyKey)

  const done = (await listOfflineTasks({ ...owner }, storage))[0]
  assert.equal(done.status, 'DELIVERED')
  assert.equal(done.serverRef, 'insp_delivered_1')
  assert.equal(done.files[0].status, 'SUBMITTED')
  assert.equal(done.files[1].status, 'SUBMITTED')
})

test('T137-GPT-02 回归：离线队列与名单快照严格按原账号与组织隔离，换账号不可见且断网恢复不代发，旧无归属任务受保护', async () => {
  const storage = createMemoryQueueStorage()
  const staffOwner = { ownerAccountRef: 'acct_staff_7592', ownerOrganizerRef: 'org_1136', ownerRole: 'ORGANIZER_STAFF' }
  const organizerOwner = { ownerAccountRef: 'acct_org_7591', ownerOrganizerRef: 'org_1136', ownerRole: 'ORGANIZER_ADMIN' }
  const merchantOwner = { ownerAccountRef: 'acct_mer_7593', ownerOrganizerRef: '', ownerRole: 'FOOD_MERCHANT' }

  // 缺 ownerAccountRef 禁止入队
  await assert.rejects(() => enqueueOfflineTask({ kind: 'INSPECTION', marketRef: 'mkt_1', onsiteRef: 'ons_1' }, storage))

  // staff 离线暂存一条巡查，并模拟设备中遗留一条无归属旧版任务
  const staffTask = await enqueueOfflineTask({
    ...staffOwner,
    kind: 'INSPECTION',
    marketRef: 'mkt_1',
    onsiteRef: 'ons_1',
    targetRef: 'ons_1',
    title: 'staff 私有离线巡查',
    payload: { outcomeCode: 'ABNORMAL', factsSummary: '仅归属 staff 的巡查事实' },
    files: [{ name: 'staff.png', type: 'image/png', blob: new Blob(['staff-img'], { type: 'image/png' }) }],
  }, storage)
  await storage.put({
    id: 'off_legacy_unowned',
    idempotencyKey: 'off_legacy_key',
    kind: 'INSPECTION',
    marketRef: 'mkt_1',
    onsiteRef: 'ons_1',
    targetRef: 'ons_1',
    title: '旧版无主任务',
    payload: { outcomeCode: 'NORMAL', factsSummary: '旧任务' },
    files: [],
    status: 'PENDING_OFFLINE',
    createdAt: '2026-12-07T00:00:00.000Z',
  })

  // 模拟 localStorage 验证名单快照按账号分区隔离
  const lsMap = new Map()
  const prevLocalStorage = globalThis.localStorage
  globalThis.localStorage = {
    setItem: (k, v) => lsMap.set(k, String(v)),
    getItem: k => (lsMap.has(k) ? lsMap.get(k) : null),
    removeItem: k => lsMap.delete(k),
  }
  try {
    saveRosterSnapshot('mkt_1', [{ onsiteRef: 'ons_1', merchantName: '桂花糖水铺' }], '2026-12-08T00:00:00Z', staffOwner)
    assert.equal(loadRosterSnapshot('mkt_1', organizerOwner), null)
    assert.equal(loadRosterSnapshot('mkt_1', merchantOwner), null)
    assert.equal(loadRosterSnapshot('mkt_1', null), null)
    assert.equal(loadRosterSnapshot('mkt_1', staffOwner)?.records?.length, 1)
  } finally {
    globalThis.localStorage = prevLocalStorage
  }

  // 切换到 organizer：看不到 staff 任务与旧版无主任务，仅获脱敏数量提醒；联网恢复也绝不代发
  assert.deepEqual(await listOfflineTasks({ ...organizerOwner, marketRef: 'mkt_1' }, storage), [])
  const foreignForOrg = await summarizeForeignOfflineTasks({ ...organizerOwner, marketRef: 'mkt_1' }, storage)
  assert.deepEqual(foreignForOrg, { total: 2, otherAccountCount: 1, legacyUnownedCount: 1 })

  let orgUploadCount = 0
  let orgSubmitCount = 0
  const orgFlush = await flushOfflineTasks({
    currentAccountRef: organizerOwner.ownerAccountRef,
    currentOrganizerRef: organizerOwner.ownerOrganizerRef,
    storage,
    uploadFile: async () => { orgUploadCount++; return { fileRef: 'bad_file' } },
    executeTask: async () => { orgSubmitCount++; return { inspectionRef: 'bad_insp' } },
    filter: { marketRef: 'mkt_1' },
  })
  assert.equal(orgFlush.delivered, 0)
  assert.equal(orgFlush.total, 0)
  assert.equal(orgFlush.skippedForeign, 2)
  assert.equal(orgUploadCount, 0)
  assert.equal(orgSubmitCount, 0)

  // 切换到 merchant 同样零可见、零代发
  assert.deepEqual(await listOfflineTasks({ ...merchantOwner }, storage), [])

  // 切回原 staff：原任务完整保留（未因正常退出被清空），仅补发自己的任务，旧无主任务依然保护不代发
  const staffVisible = await listOfflineTasks({ ...staffOwner, marketRef: 'mkt_1' }, storage)
  assert.equal(staffVisible.length, 1)
  assert.equal(staffVisible[0].id, staffTask.id)
  assert.ok(staffVisible[0].files[0].blob)

  const staffFlush = await flushOfflineTasks({
    currentAccountRef: staffOwner.ownerAccountRef,
    currentOrganizerRef: staffOwner.ownerOrganizerRef,
    storage,
    uploadFile: async () => ({ fileRef: 'fil_staff_1' }),
    preparePayload: async (task, refs) => ({ ...task.payload, expectedVersion: 5, fileRefs: refs }),
    executeTask: async (task) => ({ inspectionRef: `insp_by_${task.ownerAccountRef}` }),
    filter: { marketRef: 'mkt_1' },
  })
  assert.equal(staffFlush.delivered, 1)
  assert.equal(staffFlush.skippedForeign, 1)
  assert.equal((await listOfflineTasks({ ...staffOwner, marketRef: 'mkt_1' }, storage))[0].serverRef, 'insp_by_acct_staff_7592')
  // 旧无主任务仍然完整保留在存储中，未被误删也未被误发
  const allLeft = await storage.getAll()
  assert.equal(allLeft.find(x => x.id === 'off_legacy_unowned')?.status, 'PENDING_OFFLINE')
})

test('T137-GPT-03 回归：提交前失败、服务端成功但响应丢失、补发响应再次丢失均严格复用原键与原指纹零重复写入', async () => {
  const storage = createMemoryQueueStorage()
  const owner = { ownerAccountRef: 'acct_staff_7592', ownerOrganizerRef: 'org_1136', ownerRole: 'ORGANIZER_STAFF' }

  // 模拟与服务端 OnsiteServiceImpl + IdempotencyGuardImpl 完全一致的幂等状态机
  let serverVersion = 10
  const idemLedger = new Map() // key -> { fingerprint, result }
  const createdInspections = []
  function fakeServerInspect(payload, idempotencyKey) {
    const fingerprint = JSON.stringify(payload)
    if (idemLedger.has(idempotencyKey)) {
      const prev = idemLedger.get(idempotencyKey)
      if (prev.fingerprint !== fingerprint) {
        const err = new Error('IDEMPOTENCY_KEY_CONFLICT')
        err.status = 409
        throw err
      }
      return { ...prev.result, replayed: true }
    }
    if (payload.expectedVersion !== serverVersion) {
      const err = new Error('CONCURRENCY_CONFLICT')
      err.status = 409
      throw err
    }
    serverVersion++
    const created = { inspectionRef: `insp_${createdInspections.length + 1}`, factsSummary: payload.factsSummary, replayed: false }
    createdInspections.push(created)
    idemLedger.set(idempotencyKey, { fingerprint, result: created })
    return created
  }

  // 场景 1：提交前失败（上传照片前网络断开 -> 未落库；恢复后补发落库 1 条）
  const preFailTask = await enqueueOfflineTask({
    ...owner,
    idempotencyKey: createOfflineId(),
    attemptSubmitted: false,
    kind: 'INSPECTION',
    marketRef: 'mkt_1',
    onsiteRef: 'ons_1',
    targetRef: 'ons_1',
    title: '场景1提交前失败',
    payload: { expectedVersion: serverVersion, outcomeCode: 'NORMAL', factsSummary: '场景1唯一正文' },
    files: [{ name: 's1.png', type: 'image/png', blob: new Blob(['s1'], { type: 'image/png' }) }],
  }, storage)

  const s1Fail = await flushOfflineTasks({
    currentAccountRef: owner.ownerAccountRef,
    currentOrganizerRef: owner.ownerOrganizerRef,
    storage,
    uploadFile: async () => { throw new TypeError('Failed to fetch') },
    preparePayload: async (t, refs) => ({ ...t.payload, expectedVersion: serverVersion, fileRefs: refs }),
    executeTask: async (t) => fakeServerInspect(t.payload, t.idempotencyKey),
  })
  assert.equal(s1Fail.pending, 1)
  assert.equal(createdInspections.length, 0)

  const s1Ok = await flushOfflineTasks({
    currentAccountRef: owner.ownerAccountRef,
    currentOrganizerRef: owner.ownerOrganizerRef,
    storage,
    uploadFile: async () => ({ fileRef: 'fil_s1' }),
    preparePayload: async (t, refs) => ({ ...t.payload, expectedVersion: serverVersion, fileRefs: refs }),
    executeTask: async (t) => fakeServerInspect(t.payload, t.idempotencyKey),
  })
  assert.equal(s1Ok.delivered, 1)
  assert.equal(createdInspections.filter(x => x.factsSummary === '场景1唯一正文').length, 1)
  assert.equal((await listOfflineTasks({ ...owner }, storage)).find(x => x.id === preFailTask.id)?.serverRef, 'insp_1')

  // 场景 2：在线首发服务端 201 成功但响应丢失 -> 补发严禁改写 expectedVersion，必须复用原键命中幂等
  const s2Key = createOfflineId()
  const s2FrozenPayload = {
    expectedVersion: serverVersion, // = 11
    outcomeCode: 'NORMAL',
    factsSummary: '场景2响应丢失唯一正文',
    fileRefs: ['fil_s2_preuploaded'],
  }
  // 模拟服务端实际提交成功（version 11 -> 12）但客户端在读取响应时遭遇网络断开
  const s2FirstServerResult = fakeServerInspect(s2FrozenPayload, s2Key)
  assert.equal(s2FirstServerResult.inspectionRef, 'insp_2')
  assert.equal(serverVersion, 12)

  // 客户端按原键、原冻结 payload 与 attemptSubmitted=true 入队
  const s2Queued = await enqueueOfflineTask({
    ...owner,
    idempotencyKey: s2Key,
    attemptSubmitted: true,
    kind: 'INSPECTION',
    marketRef: 'mkt_1',
    onsiteRef: 'ons_1',
    targetRef: 'ons_1',
    title: '场景2响应丢失重放',
    payload: s2FrozenPayload,
    files: [{ name: 's2.png', type: 'image/png', fileRef: 'fil_s2_preuploaded', blob: null }],
  }, storage)

  let s2PrepareCalls = 0
  let s2SentVersion = null
  const s2Replay = await flushOfflineTasks({
    currentAccountRef: owner.ownerAccountRef,
    currentOrganizerRef: owner.ownerOrganizerRef,
    storage,
    uploadFile: async () => { throw new Error('不应重新上传已上传文件') },
    preparePayload: async () => { s2PrepareCalls++; throw new Error('attemptSubmitted=true 时严禁覆盖 expectedVersion') },
    executeTask: async (t) => {
      s2SentVersion = t.payload.expectedVersion
      return fakeServerInspect(t.payload, t.idempotencyKey)
    },
  })
  assert.equal(s2PrepareCalls, 0)
  assert.equal(s2SentVersion, 11) // 严格保持原 version 11，未替换为 12
  assert.equal(s2Replay.delivered, 1)
  assert.equal(createdInspections.filter(x => x.factsSummary === '场景2响应丢失唯一正文').length, 1)
  assert.equal((await listOfflineTasks({ ...owner }, storage)).find(x => x.id === s2Queued.id)?.serverRef, 'insp_2')

  // 场景 3：离线入队 -> 第一次补发服务端成功但补发响应再次丢失 -> 第二次补发依旧沿用同一冻结 version 与原键零重复写入
  const s3Key = createOfflineId()
  const s3Queued = await enqueueOfflineTask({
    ...owner,
    idempotencyKey: s3Key,
    attemptSubmitted: false,
    kind: 'INSPECTION',
    marketRef: 'mkt_1',
    onsiteRef: 'ons_1',
    targetRef: 'ons_1',
    title: '场景3补发响应再丢',
    payload: { expectedVersion: 1, outcomeCode: 'ABNORMAL', factsSummary: '场景3补发再丢唯一正文' },
    files: [{ name: 's3.png', type: 'image/png', blob: new Blob(['s3'], { type: 'image/png' }) }],
  }, storage)

  let s3PrepareCalls = 0
  let s3UploadCalls = 0
  let dropResponseOnce = true
  const s3FirstFlush = await flushOfflineTasks({
    currentAccountRef: owner.ownerAccountRef,
    currentOrganizerRef: owner.ownerOrganizerRef,
    storage,
    uploadFile: async () => { s3UploadCalls++; return { fileRef: 'fil_s3' } },
    preparePayload: async (t, refs) => {
      s3PrepareCalls++
      return { ...t.payload, expectedVersion: serverVersion, fileRefs: refs } // 冻结 expectedVersion = 12
    },
    executeTask: async (t) => {
      const res = fakeServerInspect(t.payload, t.idempotencyKey) // 服务端已成功写入 insp_3，version 12 -> 13
      if (dropResponseOnce) {
        dropResponseOnce = false
        throw new TypeError('Failed to fetch') // 模拟补发响应再次丢失
      }
      return res
    },
  })
  assert.equal(s3FirstFlush.pending, 1)
  assert.equal(s3FirstFlush.delivered, 0)
  assert.equal(s3PrepareCalls, 1)
  assert.equal(s3UploadCalls, 1)
  assert.equal(serverVersion, 13)
  assert.equal(createdInspections.filter(x => x.factsSummary === '场景3补发再丢唯一正文').length, 1)

  // 第二次补发：绝不重传照片、绝不重调 preparePayload 覆盖 version=12，严格重放命中幂等返回 insp_3
  let s3SecondSentVersion = null
  const s3SecondFlush = await flushOfflineTasks({
    currentAccountRef: owner.ownerAccountRef,
    currentOrganizerRef: owner.ownerOrganizerRef,
    storage,
    uploadFile: async () => { s3UploadCalls++; return { fileRef: 'fil_dup_forbidden' } },
    preparePayload: async () => { s3PrepareCalls++; return { expectedVersion: serverVersion } },
    executeTask: async (t) => {
      s3SecondSentVersion = t.payload.expectedVersion
      return fakeServerInspect(t.payload, t.idempotencyKey)
    },
  })
  assert.equal(s3SecondFlush.delivered, 1)
  assert.equal(s3UploadCalls, 1)
  assert.equal(s3PrepareCalls, 1)
  assert.equal(s3SecondSentVersion, 12)
  assert.equal(createdInspections.filter(x => x.factsSummary === '场景3补发再丢唯一正文').length, 1)
  assert.equal((await listOfflineTasks({ ...owner }, storage)).find(x => x.id === s3Queued.id)?.serverRef, 'insp_3')

  // 附带校验：后端明确返回的业务 503001 错误不得被 isNetworkError 误判为弱网离线
  assert.equal(isNetworkError({ name: 'ApiError', status: 503, body: { code: 503001, msg: '服务暂不可用' } }), false)
  assert.equal(isNetworkError({ name: 'ApiError', status: 502, body: {} }), true)
  assert.equal(isNetworkError(new TypeError('Failed to fetch')), true)
})
