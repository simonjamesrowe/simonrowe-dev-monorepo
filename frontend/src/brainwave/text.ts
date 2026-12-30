import type { CourseProgress, FamilyChild, Progress } from './types'

export const plural = (count: number, one: string, many = `${one}s`) => `${count} ${count === 1 ? one : many}`

/** Text with its fractions as they are typed, for anywhere that cannot stack them. */
export const plainFractions = (text: string) => text.replace(/[{}]/g, '')

const SHOWN = 15

/** A few lines a tutor can use: what is still going wrong, with what was written. */
export function tutorNote(child: FamilyChild, { days, mistakes, maths, grammar, reading }: Progress): string {
  const seen = new Set<string>()
  const words = mistakes.filter(({ word, rightSince }) => !rightSince && !seen.has(word) && seen.add(word)).slice(0, SHOWN)
    .map(({ word, typed }) => `- ${word} (wrote “${typed}”)`)
  const missed = (course: CourseProgress) => course.mistakes.filter((mistake) => !mistake.rightSince).slice(0, SHOWN)
    .map(({ skill, question, typed, answer }) =>
      plainFractions(`- ${skill}: ${question} (${typed === null ? 'asked to be shown' : `put ${typed}`}, answer ${answer})`))
  const sums = missed(maths)
  const sentences = missed(grammar)
  const stories = reading.mistakes.filter((mistake) => !mistake.rightSince).slice(0, SHOWN)
    .map(({ story, skill, question, typed, answer }) =>
      `- ${story}, ${skill.toLowerCase()}: ${question} (${typed === null ? 'asked to see it' : `put “${typed}”`}, answer “${answer}”)`)
  const answers = days.reduce((total, day) => total + day.answers, 0)
  const right = days.reduce((total, day) => total + day.right, 0)
  return [
    `${child.nickname}, Year ${child.year}, the last four weeks`,
    `Practised on ${plural(days.length, 'day')}. ${right} of ${answers} answers right first time.`,
    ...(words.length ? ['Spellings still going wrong:', ...words] : []),
    ...(sums.length ? ['Maths still going wrong:', ...sums] : []),
    ...(sentences.length ? ['Grammar and punctuation still going wrong:', ...sentences] : []),
    ...(stories.length ? ['Reading questions missed:', ...stories] : []),
    ...(words.length || sums.length || sentences.length || stories.length ? [] : ['Nothing is still going wrong.']),
  ].join('\n')
}
