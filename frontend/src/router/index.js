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
  const closeout = normalized.match(/^\/markets\/([^/]+)\/completion$/)
  if (closeout) return { name: 'closeout', marketRef: decode(closeout[1]) }
  if (normalized === '/market-closeout') return { name: 'closeout' }
  const onsite = normalized.match(/^\/onsite-participations(?:\/([^/]+))?$/)
  if (onsite) return { name: 'onsite', onsiteRef: onsite[1] ? decode(onsite[1]) : undefined }
  const marketOnsite = normalized.match(/^\/markets\/([^/]+)\/onsite$/)
  if (marketOnsite) return { name: 'onsite', marketRef: decode(marketOnsite[1]) }
  const admission = normalized.match(/^\/activity-applications(?:\/([^/]+))?$/)
  if (admission) return { name: 'activity-applications', applicationRef: admission[1] ? decode(admission[1]) : undefined }
  const marketApplications = normalized.match(/^\/markets\/([^/]+)\/applications$/)
  if (marketApplications) return { name: 'activity-applications', marketRef: decode(marketApplications[1]) }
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

  match = normalized.match(/^\/organizers\/([^/]+)\/certification$/)
  if (match) return { name: 'organizer-certification', organizerRef: decode(match[1]) }
  if (normalized === '/organizers') return { name: 'organizer-certification' }

  match = normalized.match(/^\/public\/markets(?:\/([^/]+))?$/)
  if (match) return { name: 'public-markets', marketRef: match[1] ? decode(match[1]) : undefined }

  match = normalized.match(/^\/recruitment\/invite\/([^/]+)$/)
  if (match) return { name: 'invite-landing', inviteToken: decode(match[1]) }
  if (normalized === '/recruitment/markets') return { name: 'recruiting-markets' }

  match = normalized.match(/^\/markets(?:\/([^/]+))?$/)
  if (match) return { name: 'markets', marketRef: match[1] ? decode(match[1]) : undefined }

  if (normalized === '/login') {
    const query = path.includes('?') ? new URLSearchParams(path.slice(path.indexOf('?') + 1)) : null
    const redirect = query?.get('redirect') || ''
    return { name: 'login', redirect: redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : '' }
  }
  if (normalized === '/notifications') return { name: 'notifications' }
  if (normalized === '/todos') return { name: 'todos' }
  if (normalized === '/merchant-certifications') return { name: 'merchant-certifications' }
  return { name: 'dashboard' }
}

export const currentRoute = computed(() => resolveRoute(routePath.value))
