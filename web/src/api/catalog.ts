import { query, request } from './client'
import type {
  Announcement,
  BookSummary,
  LeaderboardEntry,
  MetaStats,
  Page,
  PublicConfig,
  Question,
  Subject,
  Work,
} from '@/types'

export const catalogApi = {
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
  // 房间设置需要按科目在前端过滤，因此一次取完分页数据。
  allWorks: async (params: {
    search?: string
    subject?: string
    maxLevel?: number
    book?: string
    unit?: string
  } = {}) => {
    const items: Work[] = []
    let page = 1
    let total = 0
    do {
      const data = await request<Page<Work>>(
        `/works${query({ ...params, page, pageSize: 100 })}`,
      )
      items.push(...data.items)
      total = data.total
      if (!data.items.length) break
      page += 1
    } while (items.length < total)
    return { items, total, page: 1, pageSize: items.length }
  },
  work: (id: number) => request<Work>(`/works/${id}`),
  publicQuestions: (id: number, page = 1, pageSize = 20) =>
    request<{ work: Work; items: Question[]; total: number; page: number; pageSize: number }>(
      `/works/${id}/questions${query({ page, pageSize })}`,
    ),
}

export const systemApi = {
  health: () => request<{ status: string; online: number }>('/health'),
  meta: () => request<MetaStats>('/meta'),
  publicConfig: () => request<PublicConfig>('/config'),
  leaderboard: (limit = 20) =>
    request<{ items: LeaderboardEntry[] }>(`/leaderboard${query({ limit })}`),
  announcements: () => request<{ items: Announcement[] }>('/announcements'),
}
