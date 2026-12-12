export function aiDisposition(task) {
  if (task.taskStatusCode === 'CORRECTED') return '已由人工纠正；仍需人工认证结论'
  if (task.providerCode === 'LOCAL_UNVERIFIED_FALLBACK' || task.unverified || task.unofficialSimulation
    || ['FAILED', 'TIMEOUT', 'TIMED_OUT', 'LOW_CONFIDENCE', 'UNRECOGNIZED', 'CONFLICT', 'PENDING_MANUAL', 'TRANSFERRED_TO_HUMAN'].includes(task.taskStatusCode)) return '转人工处理'
  return '转人工核对；AI 结果不等于认证结论'
}
