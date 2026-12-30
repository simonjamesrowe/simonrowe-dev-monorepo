import type { FamilyChild, Progress } from './types'

export const plural = (count: number, one: string, many = `${one}s`) => `${count} ${count === 1 ? one : many}`

const SHOWN = 15

/** A few lines a tutor can use: the words still going wrong, with what was written. */
export function tutorNote(child: FamilyChild, { days, mistakes }: Progress): string {
  const still = mistakes.filter((mistake) => !mistake.rightSince)
  const seen = new Set<string>()
  const lines = still.filter(({ word }) => !seen.has(word) && seen.add(word)).slice(0, SHOWN)
    .map(({ word, typed }) => `- ${word} (wrote “${typed}”)`)
  const answers = days.reduce((total, day) => total + day.answers, 0)
  const right = days.reduce((total, day) => total + day.right, 0)
  return [
    `${child.nickname}, Year ${child.year}, spelling over the last four weeks`,
    `Practised on ${plural(days.length, 'day')}. ${right} of ${answers} words right first time.`,
    ...(lines.length ? ['Still going wrong:', ...lines] : ['Nothing is still going wrong.']),
  ].join('\n')
}
