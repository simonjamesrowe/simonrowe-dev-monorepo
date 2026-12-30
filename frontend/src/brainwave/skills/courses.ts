import type { Course } from '../types'

/** What maths and grammar each say for themselves. Everything else about the two is the same. */
export const COURSES: Record<Course, { name: string; start: string; lead: string; test: string; notepad: boolean }> = {
  maths: {
    name: 'Maths', start: 'Start maths', test: 'Arithmetic test', notepad: true,
    lead: 'Six questions, picked for you. Some you do in your head, and some you work out in your notepad.',
  },
  grammar: {
    name: 'Grammar', start: 'Start grammar', test: 'Grammar test', notepad: false,
    lead: 'Six questions, picked for you. Words, sentences and punctuation.',
  },
}
