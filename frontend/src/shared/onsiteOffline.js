/**
 * P-06 弱网/离线现场兜底队列：
 * - 使用 IndexedDB（测试环境可注入内存适配器）保存待发送照片 Blob 与任务载荷，刷新页面不丢失；
 * - 强制按原登录账号（ownerAccountRef）与必要组织范围（ownerOrganizerRef）隔离，换账号绝不展示他人详情或自动代发；
 * - 保留无法确认归属的旧版任务且禁止由他人代发，正常退出不清空未发送工作；
 * - 首发前或首次补发发出前即持久化冻结 idempotencyKey、expectedVersion 与 fileRefs（attemptSubmitted=true），
 *   无论“提交前失败”“服务端成功但响应丢失”还是“补发响应再次丢失”，均严格按原键与原指纹幂等重放，绝不重复写入；
 * - 离线记录到场强制仅提交 OFFLINE_PENDING，绝不伪装成已通过资格或正常签到。
 */

const DB_NAME = 'food_market_onsite_offline_v1'
const STORE_NAME = 'queue'
const ROSTER_PREFIX = 'fmp_onsite_roster_v2:'

export function isNetworkError(error) {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) return true
  if (!error) return false
  if (error.name === 'TypeError' || error.name === 'AbortError') return true
  if (typeof error.status === 'number') {
    if (error.status === 0 || error.status === 502 || error.status === 504) return true
    // 后端明确返回带业务错误码（body.code）的 503（如 503001 数据库异常）不视作弱网离线，避免掩盖真实服务端故障
    if (error.status === 503 && (error.body?.code === undefined || error.body?.code === null)) return true
  }
  if (error.status === undefined && /fetch|network|offline|timeout|failed to fetch|load failed/i.test(String(error.message || ''))) return true
  return false
}

export function createMemoryQueueStorage() {
  const map = new Map()
  return {
    async put(item) {
      map.set(item.id, structuredClone ? structuredClone(item) : { ...item })
      return item
    },
    async getAll() {
      return Array.from(map.values()).sort((a, b) => (a.createdAt || '').localeCompare(b.createdAt || ''))
    },
    async delete(id) {
      map.delete(id)
    },
  }
}

function createIndexedDbStorage() {
  if (typeof indexedDB === 'undefined') return createMemoryQueueStorage()
  let dbPromise = null
  const openDb = () => {
    if (!dbPromise) {
      dbPromise = new Promise((resolve, reject) => {
        const req = indexedDB.open(DB_NAME, 1)
        req.onupgradeneeded = () => {
          const db = req.result
          if (!db.objectStoreNames.contains(STORE_NAME)) {
            db.createObjectStore(STORE_NAME, { keyPath: 'id' })
          }
        }
        req.onsuccess = () => resolve(req.result)
        req.onerror = () => reject(req.error)
      })
    }
    return dbPromise
  }
  return {
    async put(item) {
      const db = await openDb()
      return new Promise((resolve, reject) => {
        const tx = db.transaction(STORE_NAME, 'readwrite')
        tx.objectStore(STORE_NAME).put(item)
        tx.oncomplete = () => resolve(item)
        tx.onerror = () => reject(tx.error)
      })
    },
    async getAll() {
      const db = await openDb()
      return new Promise((resolve, reject) => {
        const tx = db.transaction(STORE_NAME, 'readonly')
        const req = tx.objectStore(STORE_NAME).getAll()
        req.onsuccess = () => resolve((req.result || []).sort((a, b) => (a.createdAt || '').localeCompare(b.createdAt || '')))
        req.onerror = () => reject(req.error)
      })
    },
    async delete(id) {
      const db = await openDb()
      return new Promise((resolve, reject) => {
        const tx = db.transaction(STORE_NAME, 'readwrite')
        tx.objectStore(STORE_NAME).delete(id)
        tx.oncomplete = () => resolve()
        tx.onerror = () => reject(tx.error)
      })
    },
  }
}

let activeStorage = null
function storageOf(custom) {
  if (custom) return custom
  if (!activeStorage) activeStorage = createIndexedDbStorage()
  return activeStorage
}

function normalizeOwner(owner) {
  if (!owner) return { ownerAccountRef: '', ownerOrganizerRef: '', ownerRole: '' }
  if (typeof owner === 'string') {
    return { ownerAccountRef: owner.trim(), ownerOrganizerRef: '', ownerRole: '' }
  }
  return {
    ownerAccountRef: String(owner.ownerAccountRef || owner.accountRef || '').trim(),
    ownerOrganizerRef: String(owner.ownerOrganizerRef ?? owner.organizerRef ?? '').trim(),
    ownerRole: String(owner.ownerRole || owner.role || '').trim(),
  }
}

function rosterStorageKey(marketRef, owner) {
  const { ownerAccountRef, ownerOrganizerRef } = normalizeOwner(owner)
  if (!marketRef || !ownerAccountRef) return ''
  return `${ROSTER_PREFIX}${ownerAccountRef}:${ownerOrganizerRef || '_'}:${marketRef}`
}

export function saveRosterSnapshot(marketRef, records, syncedAt = new Date().toISOString(), owner = null) {
  if (typeof localStorage === 'undefined') return
  const normalized = normalizeOwner(owner)
  const key = rosterStorageKey(marketRef, normalized)
  if (!key) return
  try {
    localStorage.setItem(key, JSON.stringify({
      marketRef,
      syncedAt,
      ownerAccountRef: normalized.ownerAccountRef,
      ownerOrganizerRef: normalized.ownerOrganizerRef,
      ownerRole: normalized.ownerRole,
      records,
    }))
  } catch {
    // 存储空间不足时不阻塞主流程
  }
}

export function loadRosterSnapshot(marketRef, owner = null) {
  if (typeof localStorage === 'undefined') return null
  const normalized = normalizeOwner(owner)
  const key = rosterStorageKey(marketRef, normalized)
  if (!key) return null
  try {
    const raw = localStorage.getItem(key)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (!parsed || parsed.ownerAccountRef !== normalized.ownerAccountRef) return null
    if (String(parsed.ownerOrganizerRef || '') !== normalized.ownerOrganizerRef) return null
    return parsed
  } catch {
    return null
  }
}

export function createOfflineId() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `off_${crypto.randomUUID().replace(/-/g, '')}`
  }
  return `off_${Date.now()}_${Math.random().toString(16).slice(2, 10)}`
}

function isOwnedBy(item, ownerAccountRef, ownerOrganizerRef) {
  const expectedAccount = String(ownerAccountRef || '').trim()
  if (!expectedAccount) return false
  const itemAccount = String(item?.ownerAccountRef || '').trim()
  // 无归属旧任务或他人任务一律拒绝视作当前账号所有
  if (!itemAccount || itemAccount !== expectedAccount) return false
  if (ownerOrganizerRef !== undefined) {
    const expectedOrg = String(ownerOrganizerRef || '').trim()
    const itemOrg = String(item?.ownerOrganizerRef || '').trim()
    if (itemOrg !== expectedOrg) return false
  }
  return true
}

function matchesLocationScope(item, filter) {
  if (filter.marketRef && item.marketRef && item.marketRef !== filter.marketRef) return false
  if (filter.onsiteRef && item.onsiteRef && item.onsiteRef !== filter.onsiteRef) return false
  return true
}

export async function enqueueOfflineTask(task, customStorage) {
  const ownerAccountRef = String(task?.ownerAccountRef || '').trim()
  if (!ownerAccountRef) {
    throw new Error('离线任务必须绑定当前登录账号归属（ownerAccountRef），禁止写入无主任务。')
  }
  const store = storageOf(customStorage)
  const plainFiles = []
  for (const f of (task.files || [])) {
    let rawBlob = f.blob || null
    if (rawBlob && typeof rawBlob.arrayBuffer === 'function' && !(rawBlob instanceof ArrayBuffer)) {
      // 转成纯 Blob，彻底规避 Vue Proxy 导致的 IndexedDB DataCloneError
      const bytes = await rawBlob.arrayBuffer()
      rawBlob = new Blob([bytes], { type: f.type || rawBlob.type || 'image/jpeg' })
    }
    plainFiles.push({
      localId: String(f.localId || createOfflineId()),
      name: String(f.name || 'photo.jpg'),
      type: String(f.type || 'image/jpeg'),
      size: Number(f.size || (rawBlob?.size ?? 0)),
      blob: rawBlob,
      fileRef: f.fileRef ? String(f.fileRef) : null,
      status: f.fileRef ? 'UPLOADED' : 'PENDING_UPLOAD',
    })
  }
  const record = {
    id: String(task.id || createOfflineId()),
    idempotencyKey: String(task.idempotencyKey || createOfflineId()),
    ownerAccountRef,
    ownerOrganizerRef: String(task.ownerOrganizerRef || '').trim(),
    ownerRole: String(task.ownerRole || '').trim(),
    kind: String(task.kind), // INSPECTION | RECTIFICATION | MERCHANT_SUBMISSION | OFFLINE_ATTENDANCE
    marketRef: String(task.marketRef || ''),
    onsiteRef: String(task.onsiteRef || ''),
    targetRef: String(task.targetRef || ''),
    title: String(task.title || '离线暂存现场任务'),
    payload: JSON.parse(JSON.stringify(task.payload || {})),
    attemptSubmitted: Boolean(task.attemptSubmitted),
    files: plainFiles,
    status: 'PENDING_OFFLINE',
    serverRef: null,
    lastError: '',
    createdAt: String(task.createdAt || new Date().toISOString()),
    deliveredAt: null,
  }
  await store.put(record)
  return record
}

export async function listOfflineTasks(filter = {}, customStorage) {
  const ownerAccountRef = String(filter?.ownerAccountRef || '').trim()
  if (!ownerAccountRef) return []
  const all = await storageOf(customStorage).getAll()
  return all.filter(item =>
    isOwnedBy(item, ownerAccountRef, filter.ownerOrganizerRef) && matchesLocationScope(item, filter))
}

/**
 * 仅统计不属于当前账号（或缺少归属的旧版）待发送任务数量，严禁暴露他人任务标题、正文或照片信息。
 */
export async function summarizeForeignOfflineTasks(filter = {}, customStorage) {
  const ownerAccountRef = String(filter?.ownerAccountRef || '').trim()
  const all = await storageOf(customStorage).getAll()
  let otherAccountCount = 0
  let legacyUnownedCount = 0
  for (const item of all) {
    if (item.status === 'DELIVERED') continue
    if (!matchesLocationScope(item, filter)) continue
    if (ownerAccountRef && isOwnedBy(item, ownerAccountRef, filter.ownerOrganizerRef)) continue
    if (!String(item?.ownerAccountRef || '').trim()) {
      legacyUnownedCount++
    } else {
      otherAccountCount++
    }
  }
  return {
    total: otherAccountCount + legacyUnownedCount,
    otherAccountCount,
    legacyUnownedCount,
  }
}

export async function removeOfflineTask(id, customStorage, owner = null) {
  const store = storageOf(customStorage)
  if (owner) {
    const normalized = normalizeOwner(owner)
    const all = await store.getAll()
    const target = all.find(item => item.id === id)
    if (!target || !isOwnedBy(target, normalized.ownerAccountRef, normalized.ownerOrganizerRef || undefined)) {
      return
    }
  }
  await store.delete(id)
}

/**
 * 网络恢复后顺序补发当前登录账号自己的待发送离线任务：
 * 1) 强校验 currentAccountRef 与任务 ownerAccountRef/ownerOrganizerRef 一致，他人任务与无归属旧任务原样保留且绝不代发；
 * 2) 逐张上传未上传的本地照片 Blob 并立即落盘 fileRef，防止半途中断重复上传；
 * 3) 对从未发出过的任务（attemptSubmitted=false），先通过 preparePayload 补齐 expectedVersion 与 fileRefs，
 *    并在发出网络请求前持久化冻结 payload 与 attemptSubmitted=true；
 * 4) 对已发出过或响应丢失的任务（attemptSubmitted=true），严禁改写 expectedVersion 或 fileRefs，
 *    严格以原 idempotencyKey 与原冻结 payload 幂等重放，杜绝重复写入。
 */
export async function flushOfflineTasks({
  currentAccountRef,
  currentOrganizerRef,
  getCurrentAccountRef,
  uploadFile,
  preparePayload,
  executeTask,
  filter = {},
  onUpdate,
  storage: customStorage,
}) {
  const store = storageOf(customStorage)
  const actorRef = String(currentAccountRef || filter?.ownerAccountRef || '').trim()
  const actorOrgRef = currentOrganizerRef !== undefined
    ? String(currentOrganizerRef || '').trim()
    : (filter?.ownerOrganizerRef !== undefined ? String(filter.ownerOrganizerRef || '').trim() : undefined)

  if (!actorRef) {
    return { total: 0, delivered: 0, pending: 0, failed: 0, skippedForeign: 0, items: [] }
  }

  const foreign = await summarizeForeignOfflineTasks({
    ...filter,
    ownerAccountRef: actorRef,
    ownerOrganizerRef: actorOrgRef,
  }, store)

  const items = (await listOfflineTasks({
    ...filter,
    ownerAccountRef: actorRef,
    ownerOrganizerRef: actorOrgRef,
  }, store)).filter(item => item.status !== 'DELIVERED')

  const summary = {
    total: items.length,
    delivered: 0,
    pending: 0,
    failed: 0,
    skippedForeign: foreign.total,
    items: [],
  }

  const stillSameActor = (item) => {
    if (typeof getCurrentAccountRef !== 'function') return true
    return String(getCurrentAccountRef() || '').trim() === item.ownerAccountRef
  }

  for (const item of items) {
    if (!isOwnedBy(item, actorRef, actorOrgRef) || !stillSameActor(item)) {
      summary.skippedForeign++
      continue
    }

    item.status = 'SENDING'
    item.lastError = ''
    await store.put(item)
    onUpdate?.(item)

    try {
      const uploadedRefs = []
      for (const fileEntry of item.files) {
        if (!stillSameActor(item)) {
          throw Object.assign(new Error('登录账号已切换，已中止补发以防止事实串号。'), { code: 'ACCOUNT_SWITCHED' })
        }
        if (fileEntry.fileRef) {
          fileEntry.status = 'UPLOADED'
          uploadedRefs.push(fileEntry.fileRef)
          continue
        }
        fileEntry.status = 'UPLOADING'
        await store.put(item)
        onUpdate?.(item)

        const blobObj = fileEntry.blob instanceof File
          ? fileEntry.blob
          : new File([fileEntry.blob], fileEntry.name, { type: fileEntry.type || 'image/jpeg' })
        const receipt = await uploadFile(blobObj)
        fileEntry.fileRef = receipt.fileRef
        fileEntry.status = 'UPLOADED'
        await store.put(item)
        onUpdate?.(item)
        uploadedRefs.push(receipt.fileRef)
      }

      if (!stillSameActor(item)) {
        throw Object.assign(new Error('登录账号已切换，已中止补发以防止事实串号。'), { code: 'ACCOUNT_SWITCHED' })
      }

      if (!item.attemptSubmitted) {
        if (typeof preparePayload === 'function') {
          const prepared = await preparePayload(item, uploadedRefs)
          if (prepared && typeof prepared === 'object') {
            item.payload = JSON.parse(JSON.stringify(prepared))
          }
        }
        // 关键持久化屏障：在真正发出写请求前先将冻结后的 payload 与 attemptSubmitted=true 写入本地队列
        item.attemptSubmitted = true
        await store.put(item)
        onUpdate?.(item)
      }

      if (!stillSameActor(item)) {
        throw Object.assign(new Error('登录账号已切换，已中止补发以防止事实串号。'), { code: 'ACCOUNT_SWITCHED' })
      }

      const result = await executeTask(item, uploadedRefs)
      item.status = 'DELIVERED'
      item.deliveredAt = new Date().toISOString()
      item.serverRef = result?.inspectionRef || result?.rectificationRef || result?.onsiteRef || result?.factRef || 'OK'
      item.files.forEach(f => {
        f.status = 'SUBMITTED'
        f.blob = null // 已送达服务端后释放本地二进制体
      })
      await store.put(item)
      onUpdate?.(item)
      summary.delivered++
      summary.items.push(item)
    } catch (error) {
      if (error?.code === 'ACCOUNT_SWITCHED') {
        item.status = 'PENDING_OFFLINE'
        item.lastError = '检测到登录账号变化，已保留在原账号队列中待原账号补发。'
        await store.put(item)
        onUpdate?.(item)
        summary.skippedForeign++
        break
      }
      if (isNetworkError(error)) {
        item.status = 'PENDING_OFFLINE'
        item.lastError = '网络仍未连通或响应丢失，已保留原幂等键、请求指纹与照片，稍后可安全幂等补发。'
        summary.pending++
      } else {
        item.status = 'FAILED'
        item.lastError = error?.message || '服务端拒绝该补发请求，请核对最新状态或版本号后重试。'
        summary.failed++
      }
      await store.put(item)
      onUpdate?.(item)
      summary.items.push(item)
    }
  }
  return summary
}
