export function lifecycleCommands(market) {
  const commands = []
  if (market.lifecycleStatus === 'CREATED_NOT_OPEN') {
    if (market.applicationStatus !== 'OPEN') commands.push(['application-open', '开放申请'])
    if (market.applicationStatus === 'OPEN') commands.push(['application-stop', '停止申请'])
    if (market.applicationStatus === 'STOPPED') commands.push(['ready-to-start', '标记待开始'])
  }
  if (market.lifecycleStatus === 'WAITING_TO_START') commands.push(['start', '记录事实开始'])
  if (['CREATED_NOT_OPEN', 'WAITING_TO_START'].includes(market.lifecycleStatus)) commands.push(['cancel', '取消市集'])
  if (market.lifecycleStatus === 'STARTED') commands.push(['fact-end', '记录事实结束'], ['terminate', '终止市集'])
  return commands
}
