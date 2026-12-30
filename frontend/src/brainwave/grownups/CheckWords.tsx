import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { useClips } from '../player'
import type { FamilyWord } from '../types'
import { Loading, Problem } from '../ui'
import { FAMILY, useFamilyApi } from './family'

const WORDS = ['words-to-check']

/** Recordings a grown-up may like to hear. Nothing here waits for them. */
export function CheckWords() {
  const api = useFamilyApi()
  const words = useQuery({ queryKey: WORDS, queryFn: api.wordsToCheck, refetchOnMount: 'always' })
  const play = useClips(api.clip)
  if (words.error && !words.data) return <Problem error={words.error} onRetry={() => void words.refetch()} />
  if (!words.data) return <Loading />
  const flagged = words.data.filter((word) => word.problem)
  const school = words.data.filter((word) => !word.problem)
  const list = (shown: FamilyWord[]) => (
    <ul className="bw-check">{shown.map((word) => <Row key={word.id} word={word} play={(file) => { play(file).catch(() => undefined) }} />)}</ul>
  )
  return (
    <>
      <h1 className="bw-h1">Listen to the words</h1>
      <p className="bw-lead">You don’t have to check anything here. The voice is a computer’s, so now and then it says a word oddly. When a child says so, the word is shown to them instead. Changing its sentence makes a new recording.</p>
      <section className="bw-panel">
        <h2 className="bw-h2">Not being said</h2>
        {flagged.length ? list(flagged) : <p className="bw-soft">None.</p>}
      </section>
      {school.length > 0 && <section className="bw-panel"><h2 className="bw-h2">This week’s school words</h2>{list(school)}</section>}
    </>
  )
}

function Row({ word, play }: { word: FamilyWord; play: (file: string) => void }) {
  const api = useFamilyApi()
  const client = useQueryClient()
  const [sentence, setSentence] = useState<string | null>(null)
  const change = useMutation({
    mutationFn: (input: Parameters<typeof api.checkWord>[1]) => api.checkWord(word.id, input),
    onSuccess: (words) => {
      setSentence(null)
      client.setQueryData(WORDS, words)
      void client.invalidateQueries({ queryKey: FAMILY })
    },
  })
  const extra = word.source === 'EXTRA'
  return (
    <li>
      <div className="bw-row">
        <span className="bw-grow"><b className="bw-check__word">{word.text}</b> {word.problem && <span className="bw-chip bw-chip--look">{word.problem}</span>}<br /><span className="bw-soft">{word.sentence ?? 'No sentence yet'}</span></span>
        {word.clip ? <button type="button" className="bw-btn" aria-label={`Hear ${word.text}`} onClick={() => play(word.clip!)}>Hear it</button> : <span className="bw-soft">No recording yet</span>}
      </div>
      {sentence === null
        ? (
          <div className="bw-row">
            {word.problem && word.clip && <button type="button" className="bw-btn bw-btn--line" disabled={change.isPending} onClick={() => change.mutate({ verdict: 'FINE' })}>Sounds fine</button>}
            <button type="button" className="bw-btn bw-btn--line" onClick={() => setSentence(word.sentence ?? '')}>Change the sentence</button>
            {extra
              ? <button type="button" className="bw-btn bw-btn--line" disabled={change.isPending} onClick={() => change.mutate({ verdict: 'LEAVE_OUT' })}>Leave this word out</button>
              : <button type="button" className="bw-btn bw-btn--line" disabled={change.isPending} onClick={() => change.mutate({ verdict: 'NO_VOICE' })}>Show it, don’t say it</button>}
          </div>
        )
        : (
          <form className="bw-row" onSubmit={(event) => { event.preventDefault(); change.mutate({ sentence }) }}>
            <label className="bw-field bw-grow">Sentence with “{word.text}” in it once<input value={sentence} maxLength={200} onChange={(event) => setSentence(event.target.value)} /></label>
            <button type="submit" className="bw-btn" disabled={change.isPending}>Save and record</button>
            <button type="button" className="bw-btn bw-btn--line" onClick={() => setSentence(null)}>Cancel</button>
          </form>
        )}
      {change.error && <Problem error={change.error} />}
    </li>
  )
}
