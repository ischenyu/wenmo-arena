// Low-level HTTP client shared by feature API modules. No endpoint knowledge
// lives here, which keeps auth/catalog/admin independently testable.
import { API_BASE } from '@/config/server'

const TOKEN_KEY = 'wenmo.token'
const GUEST_TOKEN_KEY = 'wenmo.guest.token'

let token = localStorage.getItem(TOKEN_KEY) || sessionStorage.getItem(GUEST_TOKEN_KEY) || ''

export class APIError extends Error {
  status: number

  constructor(message: string, status: number) {
    super(message)
    this.status = status
    this.name = 'APIError'
  }
}

export function setAPIToken(value: string | null, persist = true) {
  token = value || ''
  if (!token) {
    localStorage.removeItem(TOKEN_KEY)
    sessionStorage.removeItem(GUEST_TOKEN_KEY)
    return
  }
  if (persist) {
    localStorage.setItem(TOKEN_KEY, token)
    sessionStorage.removeItem(GUEST_TOKEN_KEY)
  } else {
    sessionStorage.setItem(GUEST_TOKEN_KEY, token)
    localStorage.removeItem(TOKEN_KEY)
  }
}

export function getAPIToken() {
  return token
}

export interface RequestOptions {
  method?: string
  body?: unknown
  signal?: AbortSignal
  quietAuth?: boolean
}

function authHeader(): Record<string, string> {
  return token ? { Authorization: `Bearer ${token}` } : {}
}

async function errorMessage(response: Response, fallback: string) {
  let message = fallback
  try {
    const data = await response.json()
    if (typeof data?.error === 'string') message = data.error
    else if (typeof data?.message === 'string') message = data.message
  } catch {
    /* non-JSON error body */
  }
  return message
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json', ...authHeader() }
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'

  let response: Response
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method: options.method || 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    })
  } catch (error) {
    if ((error as Error).name === 'AbortError') throw error
    throw new APIError('网络连接失败，请检查服务是否在线', 0)
  }

  if (response.status === 401 && !options.quietAuth) {
    window.dispatchEvent(new CustomEvent('wenmo:auth-expired'))
  }
  if (!response.ok) {
    throw new APIError(
      await errorMessage(response, `请求失败 (${response.status})`),
      response.status,
    )
  }
  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}

export async function upload<T>(path: string, form: FormData, fallback: string): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    method: 'POST',
    headers: authHeader(),
    body: form,
  })
  if (!response.ok) {
    throw new APIError(await errorMessage(response, fallback), response.status)
  }
  return (await response.json()) as T
}

export function query(params: Record<string, string | number | boolean | undefined | null>) {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  }
  const raw = search.toString()
  return raw ? `?${raw}` : ''
}
