export interface AdminStats {
  users: number
  works: number
  questions: number
  matches: number
  activeToday: number
}

export interface Announcement {
  id: number
  title: string
  content: string
  active: boolean
  pinned: boolean
  createdAt: string
  updatedAt: string
}

export interface SecurityEvent {
  id: number
  userId?: number
  kind: string
  detail: string
  ip: string
  createdAt: string
}

export interface ActivityEvent {
  id: number
  userId?: number
  eventType: string
  mode?: string
  subject?: string
  questionId?: number
  correct?: boolean
  points: number
  detail?: Record<string, unknown>
  ip?: string
  createdAt: string
}

export interface ActivityOverview {
  totalEvents: number
  todayEvents: number
  activeUsers: number
  totalAnswers: number
  correctAnswers: number
  totalPoints: number
  eventsByType: Record<string, number>
  eventsByMode: Record<string, number>
}

export interface PlayerActivitySummary {
  userId: number
  username: string
  nickname: string
  avatar: string
  isGuest: boolean
  events: number
  practiceAnswers: number
  faceAnswers: number
  roomAnswers: number
  correct: number
  wrong: number
  points: number
  lastEvent: string
  lastActiveAt?: string
}

export interface PlayerActivityDetail {
  summary: PlayerActivitySummary
  eventCounts: Record<string, number>
  timeline: ActivityEvent[]
}

export interface RiskSuspect {
  userId: number
  username: string
  nickname: string
  isGuest?: boolean
  games: number
  correctCount: number
  wrongCount: number
  accuracy: number
  netScore: number
  avgElapsedMs: number
  fastWrongCount: number
  markedAt?: string
}

export interface RiskScanResult {
  marked: number
  items: RiskSuspect[]
}

export interface ClientErrorLog {
  id: number
  userId?: number
  username?: string
  nickname?: string
  deviceId: string
  platform: string
  appVersion: string
  osVersion: string
  deviceModel: string
  level: 'fatal' | 'error' | 'warn' | 'info' | string
  kind: string
  message: string
  stackTrace?: string
  context?: Record<string, unknown>
  ip?: string
  ipLocation?: string
  occurredAt: string
  createdAt: string
}

export interface ClientErrorLogPage {
  items: ClientErrorLog[]
  total: number
  last24h: number
  page: number
  pageSize: number
}
