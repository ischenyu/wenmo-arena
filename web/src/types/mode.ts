import type { ModeQuestion } from './content'

export interface ModeFilter {
  rounds: number
  subject?: string
  maxLevel?: number
  workIds?: number[]
  qtypes?: string[]
  difficulty?: number[]
}

export interface PracticeStart {
  sessionId: string
  questions: ModeQuestion[]
  total: number
  startedAt: string
}

export interface PracticeAnswerResult {
  correct: boolean
  correctIndex?: number
  correctText: string
  selectedText: string
  points: number
  score: number
  correctCount: number
  answered: number
  total: number
  finished: boolean
  explanation: string
}

export interface ModePlayer {
  userId: number
  username: string
  nickname: string
  avatar: string
  isGuest?: boolean
  role: 'host' | 'guest'
  score: number
  correctCount: number
  rank?: number
  won?: boolean
}

export interface FaceSide {
  userId: number
  username: string
  nickname: string
  avatar: string
  role: 'host' | 'guest'
  score: number
  correctCount: number
  answeredCount: number
  total: number
  finished: boolean
  question?: ModeQuestion
}

export interface FaceReveal {
  correct: boolean
  correctIndex?: number
  correctText: string
  selectedText: string
  points: number
  explanation: string
  userId: number
}

export interface FaceState {
  matchId: string
  status: 'playing' | 'finished'
  total: number
  host: FaceSide
  guest: FaceSide
  finished?: boolean
  standings?: ModePlayer[]
  guestToken?: string
  reveal?: FaceReveal
  playerId?: number
}

export type FaceAnswerResponse = FaceState & { reveal: FaceReveal; playerId: number }
