import type {
  AdminStats,
  Announcement,
  AuthResponse,
  FaceAnswerResponse,
  FaceState,
  PracticeAnswerResult,
  PracticeStart,
  BookSummary,
  ICEConfig,
  LeaderboardEntry,
  MatchHistory,
  MetaStats,
  Page,
  PublicConfig,
  PublicProfile,
  Question,
  Subject,
  RoomView,
  SecurityEvent,
  User,
  Work,
  WSTicket,
} from '@/types'

const API_BASE = import.meta.env.VITE_API_BASE || '/api'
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

interface RequestOptions {
  method?: string
  body?: unknown
  signal?: AbortSignal
  quietAuth?: boolean
}

async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'
  if (token) headers.Authorization = `Bearer ${token}`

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
    let message = `请求失败 (${response.status})`
    try {
      const data = await response.json()
      if (typeof data?.error === 'string') message = data.error
      else if (typeof data?.message === 'string') message = data.message
    } catch {
      /* ignore */
    }
    throw new APIError(message, response.status)
  }
  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}

function query(params: Record<string, string | number | boolean | undefined | null>) {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  }
  const raw = search.toString()
  return raw ? `?${raw}` : ''
}

export const api = {
  health: () => request<{ status: string; online: number }>('/health'),
  meta: () => request<MetaStats>('/meta'),
  publicConfig: () => request<PublicConfig>('/config'),
  subjects: () => request<{ items: Subject[] }>('/subjects'),
  books: (subject = '', maxLevel = 0) =>
    request<{ items: BookSummary[] }>(`/books${query({ subject, maxLevel })}`),
  questionTypes: (subject = '') =>
    request<{ items: string[] }>(`/question-types${query({ subject })}`),
  works: (params: {
    page?: number
    pageSize?: number
    search?: string
    subject?: string
    maxLevel?: number
    book?: string
    unit?: string
  }) => request<Page<Work>>(`/works${query(params)}`),
  work: (id: number) => request<Work>(`/works/${id}`),
  publicQuestions: (id: number, page = 1, pageSize = 20) =>
    request<{ work: Work; items: Question[]; total: number; page: number; pageSize: number }>(
      `/works/${id}/questions${query({ page, pageSize })}`,
    ),
  leaderboard: (limit = 20) =>
    request<{ items: LeaderboardEntry[] }>(`/leaderboard${query({ limit })}`),
  publicUser: (id: number) => request<PublicProfile>(`/users/${id}`),
  announcements: () => request<{ items: Announcement[] }>('/announcements'),
  uploadAvatar: async (file: File) => {
    const form = new FormData()
    form.append('avatar', file)
    const response = await fetch(`${API_BASE}/auth/avatar`, {
      method: 'POST',
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      body: form,
    })
    if (!response.ok) {
      let message = '头像上传失败'
      try {
        const data = await response.json()
        if (typeof data?.error === 'string') message = data.error
      } catch {
        /* ignore */
      }
      throw new APIError(message, response.status)
    }
    return (await response.json()) as { user: User; avatar: string }
  },
  bindEmail: (payload: { email: string; password: string }) =>
    request<{ user: User; verificationSent: boolean }>('/auth/email', {
      method: 'PATCH',
      body: payload,
    }),
  resendEmailVerification: () =>
    request<{ ok: boolean; verificationSent: boolean }>('/auth/email/resend', {
      method: 'POST',
      body: {},
    }),
  verifyEmail: (payload: { token?: string; email?: string; code?: string }) =>
    request<{ ok: boolean; verified?: boolean }>('/auth/verify-email', {
      method: 'POST',
      body: payload,
      quietAuth: true,
    }),
  forgotPassword: (email: string) =>
    request<{ ok: boolean; message: string }>('/auth/forgot-password', {
      method: 'POST',
      body: { email },
      quietAuth: true,
    }),
  resetPassword: (token: string, password: string) =>
    request<{ ok: boolean }>('/auth/reset-password', {
      method: 'POST',
      body: { token, password },
      quietAuth: true,
    }),

  register: (payload: { username: string; password: string; nickname: string }) =>
    request<AuthResponse>('/auth/register', { method: 'POST', body: payload, quietAuth: true }),
  login: (payload: { username: string; password: string }) =>
    request<AuthResponse>('/auth/login', { method: 'POST', body: payload, quietAuth: true }),
  guest: (payload: { nickname?: string } = {}) =>
    request<AuthResponse>('/auth/guest', { method: 'POST', body: payload, quietAuth: true }),
  me: () => request<{ user: User }>('/auth/me'),
  logout: () => request<{ ok: boolean }>('/auth/logout', { method: 'POST' }),
  wsTicket: () => request<WSTicket>('/auth/ws-ticket', { method: 'POST' }),
  voiceICE: () => request<ICEConfig>('/auth/voice-ice'),
  updateProfile: (payload: { nickname: string }) =>
    request<{ user: User }>('/auth/profile', { method: 'PATCH', body: payload }),
  history: () => request<{ items: MatchHistory[] }>('/auth/history'),

  startPractice: (payload: {
    rounds: number
    subject?: string
    maxLevel?: number
    workIds?: number[]
    qtypes?: string[]
    difficulty?: number[]
  }) => request<PracticeStart>('/practice', { method: 'POST', body: payload }),
  answerPractice: (
    sessionId: string,
    payload: { questionId: number; index: number | null; text: string },
  ) =>
    request<PracticeAnswerResult>(`/practice/${sessionId}/answer`, {
      method: 'POST',
      body: payload,
    }),

  startFaceLocal: (payload: {
    opponentNickname: string
    rounds: number
    subject?: string
    maxLevel?: number
    workIds?: number[]
    qtypes?: string[]
    difficulty?: number[]
  }) => request<FaceState>('/face-to-face/local', { method: 'POST', body: payload }),
  startFaceToFace: (payload: {
    opponentUsername: string
    opponentPassword: string
    rounds: number
    subject?: string
    maxLevel?: number
    workIds?: number[]
    qtypes?: string[]
    difficulty?: number[]
  }) => request<FaceState>('/face-to-face', { method: 'POST', body: payload }),
  getFaceToFace: (id: string) => request<FaceState>(`/face-to-face/${id}`),
  answerFaceToFace: (
    id: string,
    payload: { guestToken?: string; questionId: number; index: number | null; text: string },
  ) => request<FaceAnswerResponse>(`/face-to-face/${id}/answer`, { method: 'POST', body: payload }),
  readyFaceToFace: (id: string, guestToken?: string) =>
    request<FaceState>(`/face-to-face/${id}/ready`, {
      method: 'POST',
      body: guestToken ? { guestToken } : {},
    }),

  adminStats: () => request<AdminStats>('/admin/stats'),
  adminAnnouncements: () => request<{ items: Announcement[] }>('/admin/announcements'),
  createAnnouncement: (payload: {
    title: string
    content: string
    active: boolean
    pinned: boolean
  }) =>
    request<{ announcement: Announcement }>('/admin/announcements', {
      method: 'POST',
      body: payload,
    }),
  updateAnnouncement: (
    id: number,
    payload: { title: string; content: string; active: boolean; pinned: boolean },
  ) =>
    request<{ announcement: Announcement }>(`/admin/announcements/${id}`, {
      method: 'PATCH',
      body: payload,
    }),
  deleteAnnouncement: (id: number) =>
    request<{ ok: boolean }>(`/admin/announcements/${id}`, { method: 'DELETE' }),
  securityEvents: () => request<{ items: SecurityEvent[] }>('/admin/security-events'),
  adminWorks: (params: { page?: number; pageSize?: number; search?: string; status?: string }) =>
    request<Page<Work>>(`/admin/works${query(params)}`),
  adminCreateWork: (payload: Partial<Work>) =>
    request<Work>('/admin/works', { method: 'POST', body: payload }),
  adminUpdateWork: (id: number, payload: Partial<Work>) =>
    request<Work>(`/admin/works/${id}`, { method: 'PUT', body: payload }),
  adminDeleteWork: (id: number) =>
    request<{ ok: boolean }>(`/admin/works/${id}`, { method: 'DELETE' }),
  adminQuestions: (params: {
    page?: number
    pageSize?: number
    search?: string
    workId?: number
    qtype?: string
    status?: string
  }) => request<Page<Question>>(`/admin/questions${query(params)}`),
  adminCreateQuestion: (payload: Record<string, unknown>) =>
    request<Question>('/admin/questions', { method: 'POST', body: payload }),
  adminUpdateQuestion: (id: number, payload: Record<string, unknown>) =>
    request<Question>(`/admin/questions/${id}`, { method: 'PUT', body: payload }),
  adminDeleteQuestion: (id: number) =>
    request<{ ok: boolean }>(`/admin/questions/${id}`, { method: 'DELETE' }),
  adminUsers: (params: { page?: number; pageSize?: number; search?: string }) =>
    request<Page<User>>(`/admin/users${query(params)}`),
  adminUpdateUser: (id: number, payload: { role?: string; status?: string }) =>
    request<User>(`/admin/users/${id}`, { method: 'PATCH', body: payload }),
}

export function roomStateFromPayload(payload: { room: RoomView | null } | null): RoomView | null {
  return payload?.room || null
}
