import { request, upload } from './client'
import { API_BASE } from '@/config/server'
import type {
  AuthResponse,
  ICEConfig,
  MatchHistory,
  OAuthLoginResponse,
  PublicProfile,
  User,
  WSTicket,
} from '@/types'

export const authApi = {
  register: (payload: { username: string; password: string; nickname: string }) =>
    request<AuthResponse>('/auth/register', { method: 'POST', body: payload, quietAuth: true }),
  login: (payload: { username: string; password: string }) =>
    request<AuthResponse>('/auth/login', { method: 'POST', body: payload, quietAuth: true }),
  guest: (payload: { nickname?: string } = {}) =>
    request<AuthResponse>('/auth/guest', { method: 'POST', body: payload, quietAuth: true }),
  oauthStartURL: (redirect = '/') =>
    `${API_BASE}/auth/oauth/start?redirect=${encodeURIComponent(redirect)}`,
  oauthExchange: (code: string) =>
    request<OAuthLoginResponse>('/auth/oauth/exchange', {
      method: 'POST',
      body: { code },
      quietAuth: true,
    }),
  me: () => request<{ user: User }>('/auth/me'),
  logout: () => request<{ ok: boolean }>('/auth/logout', { method: 'POST' }),
  wsTicket: () => request<WSTicket>('/auth/ws-ticket', { method: 'POST' }),
  voiceICE: () => request<ICEConfig>('/auth/voice-ice'),
  updateProfile: (payload: { nickname: string }) =>
    request<{ user: User }>('/auth/profile', { method: 'PATCH', body: payload }),
  history: () => request<{ items: MatchHistory[] }>('/auth/history'),
  publicUser: (id: number) => request<PublicProfile>(`/users/${id}`),
  uploadAvatar: (file: File) => {
    const form = new FormData()
    form.append('avatar', file)
    return upload<{ user: User; avatar: string }>('/auth/avatar', form, '头像上传失败')
  },
  uploadBackground: (file: File) => {
    const form = new FormData()
    form.append('background', file)
    return upload<{ user: User; background: string }>('/auth/background', form, '背景上传失败')
  },
  deleteBackground: () => request<{ user: User }>('/auth/background', { method: 'DELETE' }),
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
}
