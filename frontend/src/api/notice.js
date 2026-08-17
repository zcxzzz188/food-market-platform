import { request } from './http.js'

function pageQuery({ after = '', size = 20 } = {}) {
  const query = new URLSearchParams()
  if (after) query.set('page[after]', after)
  query.set('page[size]', String(size))
  return query.toString()
}

export async function listNotifications({ after = '', size = 20, unread = '' } = {}) {
  const query = new URLSearchParams(pageQuery({ after, size }))
  if (unread !== '') query.set('unread', String(unread))
  const result = await request(`/me/notifications?${query.toString()}`)
  return result.body
}

export async function listTodos({ after = '', size = 20, state = '' } = {}) {
  const query = new URLSearchParams(pageQuery({ after, size }))
  if (state) query.set('state', state)
  const result = await request(`/me/todos?${query.toString()}`)
  return result.body
}

export async function acknowledgeTodo(todoRef, expectedVersion) {
  const result = await request(`/todos/${encodeURIComponent(todoRef)}/acknowledge`, {
    method: 'POST',
    body: JSON.stringify({ expectedVersion }),
  })
  return result.data
}
