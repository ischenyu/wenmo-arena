export interface User {
  id: number
  username: string
  nickname: string
  role: 'player' | 'admin'
  status?: string
  avatar: string
  background?: string
  ipLocation?: string
  totalScore: number
  gamesPlayed: number
  wins: number
  createdAt?: string
  lastLoginAt?: string
  isGuest?: boolean
  email?: string
  emailVerifiedAt?: string
  banReason?: string
  bannedAt?: string
}

export interface AuthResponse {
  token: string
  expiresAt: string
  user: User
  guest?: boolean
}

export interface OAuthLoginResponse extends AuthResponse {
  redirect: string
}

export interface PublicUser {
  id: number
  username: string
  nickname: string
  avatar: string
  background?: string
  ipLocation?: string
  totalScore: number
  gamesPlayed: number
  wins: number
  createdAt: string
}

export interface MatchHistory {
  id: string
  roomCode: string
  score: number
  rank: number
  correctCount: number
  questionCount: number
  players: number
  startedAt: string
  endedAt: string
}

export interface PublicProfile {
  user: PublicUser
  history: MatchHistory[]
}

export interface LeaderboardEntry {
  rank: number
  userId: number
  nickname: string
  username: string
  avatar: string
  background?: string
  ipLocation?: string
  totalScore: number
  gamesPlayed: number
  wins: number
  winRate: number
  correctCount: number
  wrongCount: number
  accuracy: number
  netScore: number
  rankingScore: number
}
