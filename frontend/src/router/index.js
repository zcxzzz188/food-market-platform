import { computed, ref } from 'vue'

function readPath() {
  const hash = window.location.hash.replace(/^#/, '')
  return hash || '/'
}

export const routePath = ref(readPath())

window.addEventListener('hashchange', () => {
  routePath.value = readPath()
})

export function navigate(path) {
  const nextPath = path.startsWith('/') ? path : `/${path}`
  if (window.location.hash === `#${nextPath}`) {
    routePath.value = nextPath
    return
  }
  window.location.hash = nextPath
}

function decode(value) {
  return decodeURIComponent(value)
}

export function resolveRoute(path) {
  const normalized = path.split('?')[0].replace(/\/$/, '') || '/'
  let match = normalized.match(/^\/organizers\/([^/]+)\/members\/([^/]+)\/history$/)
  if (match) {
    return { name: 'history', resourceType: 'member', organizerRef: decode(match[1]), resourceRef: decode(match[2]) }
  }

  match = normalized.match(/^\/markets\/([^/]+)\/authorizations\/([^/]+)\/history$/)
  if (match) {
    return { name: 'history', resourceType: 'authorization', marketRef: decode(match[1]), resourceRef: decode(match[2]) }
  }

  match = normalized.match(/^\/markets\/([^/]+)\/reviewer-assignments\/([^/]+)\/history$/)
  if (match) {
    return { name: 'history', resourceType: 'reviewer', marketRef: decode(match[1]), resourceRef: decode(match[2]) }
  }

  match = normalized.match(/^\/organizers\/([^/]+)\/members$/)
  if (match) return { name: 'members', organizerRef: decode(match[1]) }

  match = normalized.match(/^\/markets\/([^/]+)\/authorizations$/)
  if (match) return { name: 'authorizations', marketRef: decode(match[1]) }

  match = normalized.match(/^\/markets\/([^/]+)\/reviewer-assignments$/)
  if (match) return { name: 'reviewers', marketRef: decode(match[1]) }

  if (normalized === '/login') return { name: 'login' }
  if (normalized === '/notifications') return { name: 'notifications' }
  if (normalized === '/todos') return { name: 'todos' }
  return { name: 'dashboard' }
}

export const currentRoute = computed(() => resolveRoute(routePath.value))
