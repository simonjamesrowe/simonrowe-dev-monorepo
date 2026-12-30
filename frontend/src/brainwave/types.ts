export type StickerState = 'NEED' | 'GOT' | 'SHINY'
export type Focus = 'NEXT' | 'SCHOOL' | 'AGAIN' | 'NEW'
export type RoundKind = 'PRACTICE' | 'TEST'
export type Why = 'SCHOOL' | 'AGAIN' | 'LIST' | 'EXTRA' | 'KEEP'

export interface Who { childId: string; nickname: string; mascot: string; year: number }
/** A child on the sign-in screen. `choosing` is true until they have chosen their secret pictures. */
export interface Player extends Who { choosing: boolean }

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

export type Subject = 'SPELLING' | 'MATHS' | 'READING'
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
  /** What to suggest playing, least played today first. Reading is only there once it can be played. */
  playNext: Subject[]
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
  /** They still have to choose their secret pictures. */
  choosing: boolean
  /** Weeks of new stories left for them. */
  storyWeeks: number
  /** Stories for their years that nobody has read yet. */
  storiesWaiting: number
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
}
/** What a picture's numbers and labels mean is written on Picture.Kind in the backend. */
export type PictureKind =
  'BAR' | 'CLOCK' | 'RECTANGLE' | 'TRIANGLE' | 'PARALLELOGRAM' | 'CUBOID' | 'ANGLE' | 'LINE_ANGLES' |
  'POINT_ANGLES' | 'TRIANGLE_ANGLES' | 'CROSSED_ANGLES' | 'CHART' | 'PIE' | 'GRID'
export interface Picture { kind: PictureKind; numbers: number[]; labels: string[]; description: string }

export interface MathsSkill { key: string; name: string; notepad: boolean; state: StickerState; started: boolean }
export interface MathsOverview {
  strands: { name: string; skills: MathsSkill[] }[]
  got: number
  total: number
  testSize: number
}
/** Any text here can hold a fraction, written {3/4}. */
export interface MathsQuestion {
  position: number
  go: number
  skill: string
  notepad: boolean
  text: string
  picture: Picture | null
  ask: 'NUMBER' | 'FRACTION' | 'CHOICE'
  choices: string[]
  before: string | null
  after: string | null
  /** Only on a second go. */
  hint: string | null
}
export interface MathsMethod {
  answer: string
  steps: string[]
  /** The written method, three characters to a square. */
  layout: string | null
}
export interface MathsMark {
  key: string
  skill: string
  text: string
  picture: Picture | null
  before: string | null
  after: string | null
  /** Null when they asked to be shown, or skipped it. */
  typed: string | null
  right: boolean
  state: StickerState
  method: MathsMethod
}
export interface MathsRound {
  roundId: string
  kind: RoundKind
  total: number
  /** How many of the questions need working out on paper. */
  notepad: number
  question: MathsQuestion | null
  marks: MathsMark[]
  points: number
}
export interface MathsAnswered {
  /** Null in a test, and when the answer was not marked. */
  right: boolean | null
  /** Why it was not marked. It has not used up a go. */
  note: string | null
  method: MathsMethod | null
  points: number
  became: StickerState | null
  again: boolean
  next: MathsRound
}
export interface MathsMistake {
  skill: string
  question: string
  typed: string | null
  answer: string
  day: string
  rightSince: boolean
}

export interface Cover { id: string; title: string; about: string; from: string; got: number; questions: number }
export interface ReadingOverview {
  /** Null until a grown-up has approved a story. */
  next: Cover | null
  /** The new ones left for this week. */
  fresh: Cover[]
  read: Cover[]
  finished: number
}
export type StoryAsk = 'CHOICE' | 'WORD' | 'SENTENCE'
/** Sentences are numbered from 0 through the whole story, and paragraphs from 0. */
export interface StoryText {
  id: string
  title: string
  from: string
  /** Each sentence is a line of a poem. */
  verse: boolean
  paragraphs: string[][]
  clip: string | null
  startsMs: number[]
}
export interface StoryQuestion {
  position: number
  go: number
  skill: string
  ask: StoryAsk
  text: string
  choices: string[]
  /** Both only on a second go. */
  hint: string | null
  look: number[]
}
export interface Explained { answer: string; because: string; evidence: number[] }
/** `typed` is null when they asked to be shown. */
export interface ReadingMark { skill: string; text: string; typed: string | null; right: boolean; answer: Explained }
export interface ReadingRound {
  roundId: string
  story: StoryText
  total: number
  question: StoryQuestion | null
  marks: ReadingMark[]
  points: number
}
export interface ReadingAnswered {
  /** Null when it was not marked, and `note` says why. */
  right: boolean | null
  note: string | null
  answer: Explained | null
  points: number
  /** This was the last of the story's questions to be got right. */
  finished: boolean
  again: boolean
  next: ReadingRound
}

export type StoryStatus = 'WAITING' | 'APPROVED' | 'LEFT_OUT'
export interface ListedStory { id: string; band: string; title: string; about: string; from: string; status: StoryStatus }
export interface CheckedQuestion {
  number: number
  skill: string
  ask: StoryAsk
  text: string
  choices: string[]
  answers: string[]
  evidence: number[]
  because: string
  leftOut: boolean
}
export interface WholeStory { story: ListedStory; verse: boolean; paragraphs: string[][]; questions: CheckedQuestion[] }

export interface ReadingMistake {
  story: string
  skill: string
  question: string
  typed: string | null
  answer: string
  day: string
  rightSince: boolean
}

export interface Progress {
  need: number
  got: number
  shiny: number
  /** Every subject together. */
  days: { day: string; answers: number; right: number; points: number }[]
  mistakes: { word: string; typed: string; day: string; rightSince: boolean }[]
  maths: { skills: MathsOverview; mistakes: MathsMistake[] }
  reading: {
    read: number
    finished: number
    weeksLeft: number
    skills: { name: string; asked: number; right: number }[]
    mistakes: ReadingMistake[]
  }
}
export interface ReadWord { text: string; check: boolean }
