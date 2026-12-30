import type { SkillQuestion } from '../types'

/** What a question starts with in its box: a sentence to put right is there to be changed. */
export const startsWith = ({ ask, passage }: Pick<SkillQuestion, 'ask' | 'passage'>) => ask === 'FIX' ? passage ?? '' : ''

/** Words clicked on are sent as their places in the sentence: "2,5". */
export const picked = (typed: string) => typed === '' ? [] : typed.split(',').map(Number)

/** Whether there is an answer to send yet. */
export function answerable({ ask, passage, picks }: SkillQuestion, typed: string): boolean {
  if (ask === 'PICK') return picked(typed).length === picks
  return ask === 'FIX' ? typed.trim() !== '' && typed !== passage : typed.trim() !== ''
}

/** An answer in words, for showing it back. */
export function said({ ask, passage }: Pick<SkillQuestion, 'ask' | 'passage'>, typed: string): string {
  if (ask !== 'PICK' || !passage) return typed
  const words = passage.split(' ')
  return picked(typed).map((place) => words[place].replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, '')).join(', ')
}
