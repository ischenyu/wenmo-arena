export interface RoomConfig {
  maxPlayers: number
  rounds: number
  secondsPerQuestion: number
  mode?: string
  durationMinutes?: number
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
  figure?: string
  optionFigures?: string[]
  hideChoiceText?: boolean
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
  mode?: string
  durationSeconds?: number
  endsAt?: number
  timeLeftMs?: number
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
