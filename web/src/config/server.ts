// Runtime endpoints for a separately deployed SPA. When VITE_SERVER_URL (or an
// absolute VITE_API_BASE) is set, API/WS/uploaded assets all point at the Go
// backend instead of assuming same-origin.
const serverURL = (import.meta.env.VITE_SERVER_URL || '').replace(/\/+$/, '')
const apiOverride = (import.meta.env.VITE_API_BASE || '').trim()
const wsOverride = (import.meta.env.VITE_WS_URL || '').trim()

function originOf(value: string) {
  if (!/^https?:\/\//i.test(value)) return ''
  try {
    return new URL(value).origin
  } catch {
    return ''
  }
}

export const SERVER_ORIGIN = serverURL || originOf(apiOverride)
export const API_BASE = apiOverride || `${serverURL}/api`

export function assetURL(path: string) {
  if (!path || !path.startsWith('/') || !SERVER_ORIGIN) return path
  return `${SERVER_ORIGIN}${path}`
}

export function websocketURL() {
  if (wsOverride) return wsOverride
  if (SERVER_ORIGIN) {
    const url = new URL(SERVER_ORIGIN)
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
    url.pathname = '/ws'
    return url.toString()
  }
  const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocol}//${location.host}/ws`
}
