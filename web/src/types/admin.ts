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
