import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  CHANNEL_STATUS_LABELS,
  FOLLOWUP_STATUS_LABELS,
  REACH_STATE_LABELS,
  buildReachTimeline,
} from '../src/shared/notice.js'

test('通知四态轨迹严格区分已发送、已送达、已读与已确认，绝不把发出等同于对方已读或确认', () => {
  const deliveredOnly = buildReachTimeline({
    reachStateCode: 'DELIVERED',
    sentAt: '2026-12-08T01:00:00',
    deliveredAt: '2026-12-08T01:00:00',
    readAt: null,
    confirmedAt: null,
  })
  assert.deepEqual(deliveredOnly.map(s => [s.key, s.done]), [
    ['SENT', true],
    ['DELIVERED', true],
    ['READ', false],
    ['CONFIRMED', false],
  ])

  const confirmed = buildReachTimeline({
    reachStateCode: 'CONFIRMED',
    sentAt: '2026-12-08T01:00:00',
    deliveredAt: '2026-12-08T01:00:00',
    readAt: '2026-12-08T01:02:00',
    confirmedAt: '2026-12-08T01:05:00',
  })
  assert.deepEqual(confirmed.map(s => [s.key, s.done]), [
    ['SENT', true],
    ['DELIVERED', true],
    ['READ', true],
    ['CONFIRMED', true],
  ])

  assert.match(CHANNEL_STATUS_LABELS.SENT, /不代表已读或已行动/)
  assert.match(CHANNEL_STATUS_LABELS.DELIVERED, /不代表已读或已行动/)
  assert.equal(REACH_STATE_LABELS.CONFIRMED, '收件人已确认')
  assert.equal(FOLLOWUP_STATUS_LABELS.PENDING, '待责任人跟进')
})
