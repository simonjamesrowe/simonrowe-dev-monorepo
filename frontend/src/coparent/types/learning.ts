/** One child's week in the learning game, which starts on Monday. */
export interface LearningWeek {
  nickname: string;
  /** Whether they played on each day, Monday first. */
  days: boolean[];
  /** Sentences written by the server, with `**` around what matters most. */
  lines: string[];
  /** The day this week's school words were due, while nobody has added them. Otherwise null. */
  wordsDue: string | null;
  wordsNext: string;
}

export interface LearningView {
  /** The family's linked children only. */
  children: { childId: string; week: LearningWeek }[];
  /** The game's own pages for grown-ups, or null when the caller cannot open them. */
  gameUrl: string | null;
  weeklyEmail: boolean;
}

export interface LearningDetail {
  week: LearningWeek;
  known: { subject: string; got: number; total: number; of: string }[];
  /** What they got wrong and have not got right since. */
  missed: { question: string; put: string; answer: string }[];
  papers: { id: string; title: string; full: boolean; right: number; total: number; day: string }[];
}

export interface SentPraise {
  text: string;
  signed: string;
  seenOn: string | null;
}
