import { query, request } from './client'
import type {
  ActivityOverview,
  AdminStats,
  Announcement,
  Page,
  PlayerActivityDetail,
  PlayerActivitySummary,
  Question,
  RiskScanResult,
  RiskSuspect,
  SecurityEvent,
  ClientErrorLog,
  ClientErrorLogPage,
  User,
  Work,
} from '@/types'

export const adminApi = {
  stats: () => request<AdminStats>('/admin/stats'),
  announcements: () => request<{ items: Announcement[] }>('/admin/announcements'),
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
  works: (params: { page?: number; pageSize?: number; search?: string; status?: string }) =>
    request<Page<Work>>(`/admin/works${query(params)}`),
  createWork: (payload: Partial<Work>) =>
    request<Work>('/admin/works', { method: 'POST', body: payload }),
  updateWork: (id: number, payload: Partial<Work>) =>
    request<Work>(`/admin/works/${id}`, { method: 'PUT', body: payload }),
  deleteWork: (id: number) => request<{ ok: boolean }>(`/admin/works/${id}`, { method: 'DELETE' }),
  questions: (params: {
    page?: number
    pageSize?: number
    search?: string
    workId?: number
    qtype?: string
    status?: string
  }) => request<Page<Question>>(`/admin/questions${query(params)}`),
  createQuestion: (payload: Record<string, unknown>) =>
    request<Question>('/admin/questions', { method: 'POST', body: payload }),
  updateQuestion: (id: number, payload: Record<string, unknown>) =>
    request<Question>(`/admin/questions/${id}`, { method: 'PUT', body: payload }),
  deleteQuestion: (id: number) =>
    request<{ ok: boolean }>(`/admin/questions/${id}`, { method: 'DELETE' }),
  users: (params: { page?: number; pageSize?: number; search?: string }) =>
    request<Page<User>>(`/admin/users${query(params)}`),
  updateUser: (id: number, payload: { role?: string; status?: string }) =>
    request<User>(`/admin/users/${id}`, { method: 'PATCH', body: payload }),
  analyticsOverview: () => request<ActivityOverview>('/admin/analytics/overview'),
  analyticsPlayers: (params: { page?: number; pageSize?: number; search?: string }) =>
    request<Page<PlayerActivitySummary>>(`/admin/analytics/players${query(params)}`),
  analyticsPlayer: (id: number, limit = 100) =>
    request<PlayerActivityDetail>(`/admin/analytics/players/${id}${query({ limit })}`),
  riskSuspects: () => request<{ items: RiskSuspect[]; total: number }>('/admin/risk/suspects'),
  riskScan: () => request<RiskScanResult>('/admin/risk/scan', { method: 'POST' }),
  clientLogs: (params: {
    page?: number
    pageSize?: number
    search?: string
    level?: string
    platform?: string
    days?: number
  }) => request<ClientErrorLogPage>(`/admin/client-logs${query(params)}`),
  clientLog: (id: number) =>
    request<{ log: ClientErrorLog }>(`/admin/client-logs/${id}`),
  deleteClientLog: (id: number) =>
    request<{ ok: boolean }>(`/admin/client-logs/${id}`, { method: 'DELETE' }),
}
