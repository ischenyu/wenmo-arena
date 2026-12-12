export interface User {
  id: number
  username: string
  nickname: string
  role: 'player' | 'admin'
  status?: string
  avatar: string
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

export interface SubjectLevel {
  rank: number
  name: string
  description: string
}

export interface Subject {
  code: string
  name: string
  description: string
  icon: string
  levels: SubjectLevel[]
}

export interface Work {
  id: number
  title: string
  subject: string
  book: string
  unit: string
  levelRank: number
  levelName: string
  description: string
  source: string
  status: 'published' | 'draft'
  difficulty: number
  questionCount: number
  importedAt: string
  updatedAt?: string
}

export interface Question {
  id: number
  workId: number
  workTitle?: string
  book?: string
  seq?: number
  qtype: string
  question: string
  options: [string, string, string, string] | string[]
  mode: 'choice' | 'input'
  answerIndex?: number
  answerText?: string
  answerAccept?: string
  explanation?: string
  difficulty: number
  status: 'published' | 'draft'
  source?: string
  importedAt?: string
}

export interface Page<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}

export interface BookSummary {
  book: string
  workCount: number
  questionCount: number
}

export interface LeaderboardEntry {
  rank: number
  userId: number
  nickname: string
  username: string
  avatar: string
  ipLocation?: string
  totalScore: number
  gamesPlayed: number
  wins: number
  winRate: number
}

export interface PublicUser {
  id: number
  username: string
  nickname: string
  avatar: string
  ipLocation?: string
  totalScore: number
  gamesPlayed: number
  wins: number
  createdAt: string
}

export interface PublicProfile {
  user: PublicUser
  history: MatchHistory[]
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

export interface RoomConfig {
  maxPlayers: number
  rounds: number
  secondsPerQuestion: number
  subject: string
  maxLevel: number
  workIds: number[]
  qtypes: string[]
  difficulty: number[]
}

export interface PlayerView {
  userId: number
  username: string
  nickname: string
  avatar: string
  ipLocation?: string
  isGuest?: boolean
  ready: boolean
  online: boolean
  host: boolean
  score: number
  correctCount: number
  rank?: number
  streak: number
  voiceEnabled: boolean
  voiceMode: 'p2p' | 'relay'
  voiceSlot: number
}

export interface AnswerView {
  index?: number
  text: string
  submittedAt: number
}

export interface AnswerResult {
  userId: number
  nickname: string
  avatar: string
  index?: number
  answerText: string
  correct: boolean
  points: number
  elapsedMs: number
  speedBonus: number
  streakBonus: number
}

export interface RevealView {
  correctIndex?: number
  correctText: string
  explanation: string
  answers: AnswerResult[]
  nextAt: number
}

export interface GameQuestion {
  id: number
  index: number
  total: number
  qtype: string
  workTitle: string
  question: string
  options: string[]
  mode: 'choice' | 'input'
  difficulty: number
  deadline: number
  duration: number
}

export interface GameView {
  matchId: string
  phase: 'question' | 'reveal' | 'finished'
  index: number
  total: number
  startedAt: number
  deadline?: number
  serverNow: number
  question?: GameQuestion
  reveal?: RevealView
  myAnswer?: AnswerView
  answeredIds: number[]
  scores: PlayerView[]
  secondsPerQuestion: number
}

export interface RoomView {
  code: string
  hostId: number
  status: 'waiting' | 'playing'
  config: RoomConfig
  players: PlayerView[]
  myId: number
  createdAt: number
  game?: GameView
}

export interface RoomSummary {
  code: string
  hostName: string
  playerCount: number
  maxPlayers: number
  rounds: number
  status: 'waiting' | 'playing'
  createdAt: number
}

export interface ChatMessage {
  userId: number
  nickname: string
  avatar: string
  ipLocation?: string
  isGuest?: boolean
  content: string
  time: number
  system?: boolean
}

export interface Standing {
  rank: number
  userId: number
  nickname: string
  avatar: string
  score: number
  correctCount: number
  streak: number
}

export interface GameOverPayload {
  matchId: string
  standings: Standing[]
  questionCount: number
  startedAt: number
  endedAt: number
  winners: number[]
}

export interface VoiceParticipant {
  userId: number
  nickname: string
  slot: number
  mode: 'p2p' | 'relay'
  muted: boolean
}

export interface VoiceRoster {
  participants: VoiceParticipant[]
  relay: boolean
  serverNow: number
}

export interface AdminStats {
  users: number
  works: number
  questions: number
  matches: number
  activeToday: number
}

export interface MetaStats {
  works: number
  questions: number
  players: number
  matches: number
  online: number
}

export interface PublicConfig {
  appName: string
  version: string
  buildId: string
  tagline: string
  minPlayers: number
  maxPlayers: number
  defaultRounds: number
  defaultSeconds: number
  stunUrls: string[]
  serverTime: number
  voiceRelayAvailable: boolean
  realtimeEnabled: boolean
  deployment: 'selfhosted' | 'vercel'
  music: { lobby: string; game: string }
}

export interface ModeQuestion {
  id: number
  workId: number
  workTitle: string
  qtype: string
  question: string
  options: string[]
  mode: 'choice' | 'input'
  difficulty: number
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

export interface WSTicket {
  ticket: string
  expiresAt: string
  wsPath: string
  now: number
}

export interface AuthResponse {
  token: string
  expiresAt: string
  user: User
  guest?: boolean
}

export interface ICEConfig {
  iceServers: RTCIceServer[]
  relayFallback: boolean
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
