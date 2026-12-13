import { request } from './client'
import type { ModeFilter, PracticeAnswerResult, PracticeStart } from '@/types'

export const practiceApi = {
  start: (payload: ModeFilter) =>
    request<PracticeStart>('/practice', { method: 'POST', body: payload }),
  answer: (
    sessionId: string,
    payload: { questionId: number; index: number | null; text: string },
  ) =>
    request<PracticeAnswerResult>(`/practice/${sessionId}/answer`, {
      method: 'POST',
      body: payload,
    }),
}
