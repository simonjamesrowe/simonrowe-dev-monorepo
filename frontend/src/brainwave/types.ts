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

export type Subject = 'SPELLING' | 'MATHS' | 'GRAMMAR' | 'READING'
/** What a grown-up asked for next. The key is a skill's, or a spelling pattern's. */
export interface Topic { subject: Subject; key: string; name: string }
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
  topic: Topic | null
  /** It is after the time a grown-up chose, so nothing new can be started. */
  closed: boolean
  /** A grown-up is trying the game on a copy of this child's things. */
  trying: boolean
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
  /** When the game stops each evening, such as 19:30. */
  stopsAt: string | null
  topic: Topic | null
}
/** Another grown-up who has been let in. */
export interface Helper {
  id: string
  name: string
  email: string
  /** The day they were last emailed. Null when no email has got through. */
  emailedOn: string | null
  seenOn: string | null
}
export interface Family {
  /** What only the owner sees. Null for a helper. */
  owned: {
    reminderEmail: string | null
    /** How the owner signs emails to helpers, once they have sent one. */
    name: string | null
    helpers: Helper[]
    feedback: { name: string; text: string; day: string }[]
  } | null
  children: FamilyChild[]
  devices: { id: string; label: string; addedOn: string }[]
  voiceReady: boolean
  voiceCharacters: number
  voiceLimit: number
}
/** A "well done" as the grown-up who sent it sees it. */
export interface CoparentLinks {
  /** The signed-in grown-up's own children in CoParent. */
  choices: { id: string; name: string }[]
  links: { childId: string; coparentChildId: string }[]
  /** Everybody else who has joined the family there. */
  people: { name: string; email: string }[]
}
export interface SentPraise { text: string; signed: string; seenOn: string | null }
/** One waiting for a child to see it. */
export interface Praise { id: string; text: string; signed: string }
export interface ChildDetails {
  nickname: string
  mascot: string
  year: number
  scanDay: Weekday
  stopsAt: string | null
}
/** What a picture's numbers and labels mean is written on Picture.Kind in the backend. */
export type PictureKind =
  'BAR' | 'CLOCK' | 'RECTANGLE' | 'TRIANGLE' | 'PARALLELOGRAM' | 'CUBOID' | 'ANGLE' | 'LINE_ANGLES' |
  'POINT_ANGLES' | 'TRIANGLE_ANGLES' | 'CROSSED_ANGLES' | 'CHART' | 'PIE' | 'GRID'
export interface Picture { kind: PictureKind; numbers: number[]; labels: string[]; description: string }

/** The two subjects made of skills, as they are in an address. */
export type Course = 'maths' | 'grammar'
export interface SkillItem { key: string; name: string; notepad: boolean; state: StickerState; started: boolean }
export interface SkillsOverview {
  strands: { name: string; skills: SkillItem[] }[]
  got: number
  total: number
  testSize: number
}
/** Any text here can hold a fraction, written {3/4}. */
export interface SkillQuestion {
  position: number
  go: number
  key: string
  skill: string
  /** The first they have ever been asked on this skill, so it is explained first. */
  fresh: boolean
  notepad: boolean
  text: string
  picture: Picture | null
  /** WORD is typed, PICK clicks words in the passage, and FIX types the passage out again. */
  ask: 'NUMBER' | 'FRACTION' | 'CHOICE' | 'WORD' | 'PICK' | 'FIX'
  choices: string[]
  before: string | null
  after: string | null
  /** The sentence being asked about. A word in square brackets is underlined. */
  passage: string | null
  /** How many of its words to click on. */
  picks: number
  /** Only on a second go. */
  hint: string | null
}
export interface SkillMethod {
  answer: string
  steps: string[]
  /** The written method, three characters to a square. */
  layout: string | null
}
export interface SkillMark {
  key: string
  skill: string
  text: string
  picture: Picture | null
  before: string | null
  after: string | null
  passage: string | null
  /** Null when they asked to be shown, or skipped it. */
  typed: string | null
  right: boolean
  state: StickerState
  method: SkillMethod
}
export interface SkillRound {
  roundId: string
  kind: RoundKind
  total: number
  /** How many of the questions need working out on paper. */
  notepad: number
  question: SkillQuestion | null
  marks: SkillMark[]
  points: number
}
export interface SkillAnswered {
  /** Null in a test, and when the answer was not marked. */
  right: boolean | null
  /** Why it was not marked. It has not used up a go. */
  note: string | null
  method: SkillMethod | null
  points: number
  became: StickerState | null
  again: boolean
  next: SkillRound
}
export interface SkillMistake {
  skill: string
  question: string
  typed: string | null
  answer: string
  day: string
  rightSince: boolean
}

export interface Cover { id: string; title: string; about: string; from: string; got: number; questions: number }
export interface ReadingOverview {
  /** Null until a story has been checked. */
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
/** `note` is what the check said about it. */
export interface WholeStory { story: ListedStory; note: string | null; verse: boolean; paragraphs: string[][]; questions: CheckedQuestion[] }

export interface ReadingMistake {
  story: string
  skill: string
  question: string
  typed: string | null
  answer: string
  day: string
  rightSince: boolean
}

export type PaperKind = 'GRAMMAR' | 'READING' | 'ARITHMETIC' | 'REASONING'
export interface PaperLength { questions: number; minutes: number }
export interface PaperResult { id: string; title: string; full: boolean; right: number; total: number; day: string }
export interface PapersOverview {
  papers: { kind: PaperKind; title: string; small: PaperLength; full: PaperLength }[]
  /** The name of the one being sat, or null. */
  sitting: string | null
  results: PaperResult[]
}
/** One of `skill` and `reading` is set. */
export interface PaperQuestion { skill: SkillQuestion | null; reading: StoryQuestion | null; storyId: string | null; typed: string | null }
export interface PaperMark { skill: SkillMark | null; reading: ReadingMark | null; right: boolean }
/** The questions while it is being sat, and the marks once it is over. */
export interface Paper {
  id: string
  title: string
  full: boolean
  secondsLeft: number
  stories: StoryText[]
  questions: PaperQuestion[]
  marks: PaperMark[]
  right: number
  total: number
  points: number
}

export interface CourseProgress { skills: SkillsOverview; mistakes: SkillMistake[] }
/** Everything in the curriculum for a child's years, met or not. */
export interface Curriculum {
  spelling: { key: string; name: string; met: number; got: number }[]
  maths: SkillsOverview
  grammar: SkillsOverview
  reading: { name: string; asked: number; right: number }[]
}

export interface Progress {
  need: number
  got: number
  shiny: number
  /** Every subject together. */
  days: { day: string; answers: number; right: number; points: number }[]
  mistakes: { word: string; typed: string; day: string; rightSince: boolean }[]
  maths: CourseProgress
  grammar: CourseProgress
  reading: {
    read: number
    finished: number
    weeksLeft: number
    skills: { name: string; asked: number; right: number }[]
    mistakes: ReadingMistake[]
  }
  papers: PaperResult[]
}
export interface ReadWord { text: string; check: boolean }
