export type StickerState = 'NEED' | 'GOT' | 'SHINY'
export type Focus = 'NEXT' | 'SCHOOL' | 'AGAIN' | 'NEW'
export type RoundKind = 'PRACTICE' | 'TEST'
export type Why = 'SCHOOL' | 'AGAIN' | 'LIST' | 'EXTRA' | 'KEEP'

export interface Who { childId: string; nickname: string; mascot: string; year: number }

export interface WeekWord {
  text: string
  tricky: string | null
  state: StickerState
  rightToday: boolean
  clip: string | null
  wordStartMs: number
}

export interface LeagueRow extends Who { points: number; days: number }
export interface Winner { week: string; nicknames: string[]; mascots: string[]; points: number }

export interface Home extends Who {
  week: number
  today: number
  dailyLimit: number
  best: number
  words: WeekWord[]
  again: number
  got: number
  shiny: number
  suggestion: Focus
  testSize: number
  league: LeagueRow[]
  winners: Winner[]
}

export interface AlbumSticker {
  number: number
  text: string | null
  tricky: string | null
  state: StickerState
  misses: number
}
export interface Album { band: string; list: AlbumSticker[]; extras: AlbumSticker[] }

export interface Question {
  position: number
  go: number
  why: Why | null
  sentence: string | null
  clip: string | null
  wordStartMs: number
  /** The word itself, only when there is no recording to say it. */
  show: string | null
  tricky: string | null
  spaced: boolean
}
export interface Marked { text: string; tricky: string | null; typed: string; right: boolean; state: StickerState }
export interface RoundView {
  roundId: string
  kind: RoundKind
  total: number
  question: Question | null
  marks: Marked[]
  points: number
}
export interface Answered {
  /** Null in a test, which says nothing until the end. */
  right: boolean | null
  text: string | null
  tricky: string | null
  typed: string | null
  points: number
  shiny: boolean
  again: boolean
  next: RoundView
}

export type Weekday = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY'

export interface FamilyWord {
  id: string
  text: string
  source: 'STATUTORY' | 'SCHOOL' | 'EXTRA' | 'LEFT_OUT'
  sentence: string | null
  clip: string | null
  problem: string | null
}
export interface FamilyChild {
  id: string
  nickname: string
  mascot: string
  year: number
  scanDay: Weekday
  words: FamilyWord[]
  wordsAddedOn: string | null
}
export interface Family {
  reminderEmail: string | null
  children: FamilyChild[]
  devices: { id: string; label: string; addedOn: string }[]
  toCheck: number
  voiceReady: boolean
  voiceCharacters: number
  voiceLimit: number
}
export interface ChildDetails {
  nickname: string
  mascot: string
  year: number
  scanDay: Weekday
  pictures: string[]
}
export interface Progress {
  need: number
  got: number
  shiny: number
  days: { day: string; answers: number; right: number; points: number }[]
  mistakes: { word: string; typed: string; day: string; rightSince: boolean }[]
}
export interface ReadWord { text: string; check: boolean }
