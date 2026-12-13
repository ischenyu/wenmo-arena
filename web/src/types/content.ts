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
  figure?: string
  optionFigures?: string[]
  hideChoiceText?: boolean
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

export interface ModeQuestion {
  id: number
  workId: number
  workTitle: string
  qtype: string
  question: string
  options: string[]
  figure?: string
  optionFigures?: string[]
  hideChoiceText?: boolean
  mode: 'choice' | 'input'
  difficulty: number
}
