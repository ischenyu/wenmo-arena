export interface MetaStats {
  works: number
  questions: number
  players: number
  matches: number
  online: number
}

export interface ReleaseNote {
  hash: string
  short: string
  date: string
  subject: string
  body?: string
}

export interface PublicConfig {
  appName: string
  version: string
  buildVersion?: string
  gitCommit?: string
  gitCommitShort?: string
  gitCommitDate?: string
  releases?: ReleaseNote[]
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
  oauthEnabled: boolean
  oauthProviderName: string
  deployment: 'selfhosted' | 'vercel'
  music: { lobby: string; game: string }
}

export interface WSTicket {
  ticket: string
  expiresAt: string
  wsPath: string
  now: number
}

export interface ICEConfig {
  iceServers: RTCIceServer[]
  relayFallback: boolean
}
