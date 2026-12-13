import { request } from './client'
import type { FaceAnswerResponse, FaceState, ModeFilter } from '@/types'

export interface FaceOnlineRequest extends ModeFilter {
  opponentUsername: string
  opponentPassword: string
}

export interface FaceLocalRequest extends ModeFilter {
  opponentNickname: string
}

export const duelApi = {
  startLocal: (payload: FaceLocalRequest) =>
    request<FaceState>('/face-to-face/local', { method: 'POST', body: payload }),
  startOnline: (payload: FaceOnlineRequest) =>
    request<FaceState>('/face-to-face', { method: 'POST', body: payload }),
  get: (id: string) => request<FaceState>(`/face-to-face/${id}`),
  answer: (
    id: string,
    payload: { guestToken?: string; questionId: number; index: number | null; text: string },
  ) => request<FaceAnswerResponse>(`/face-to-face/${id}/answer`, { method: 'POST', body: payload }),
  ready: (id: string, guestToken?: string) =>
    request<FaceState>(`/face-to-face/${id}/ready`, {
      method: 'POST',
      body: guestToken ? { guestToken } : {},
    }),
}
