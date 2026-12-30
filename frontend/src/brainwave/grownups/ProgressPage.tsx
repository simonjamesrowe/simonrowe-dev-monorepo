import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'

import { plural, tutorNote } from '../text'
import type { Family, FamilyChild, Progress } from '../types'
import { Loading, Problem } from '../ui'
import { shortDay, useChildTabs, useFamilyApi } from './family'

export function ProgressPage({ family }: { family: Family }) {
  const api = useFamilyApi()
  const { child, tabs } = useChildTabs(family.children)
  const progress = useQuery({ queryKey: ['progress', child.id], queryFn: () => api.progress(child.id), refetchOnMount: 'always' })
  return (
    <>
      <div className="bw-row"><h1 className="bw-h1 bw-grow">How {child.nickname} is getting on</h1>{tabs}</div>
      {progress.data
        ? <Shown key={child.id} child={child} progress={progress.data} />
        : progress.error ? <Problem error={progress.error} onRetry={() => void progress.refetch()} /> : <Loading />}
    </>
  )
}

function Shown({ child, progress }: { child: FamilyChild; progress: Progress }) {
  const [copied, setCopied] = useState('')
  const { need, got, shiny, days, mistakes } = progress
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(tutorNote(child, progress))
      setCopied('Copied. Paste it into a message to the tutor.')
    } catch {
      setCopied('This browser wouldn’t copy it.')
    }
  }
  return (
    <>
      <p className="bw-lead">
        {got + shiny} words known, {shiny} of them still known two weeks later. {need ? `${plural(need, 'word')} met but not right yet.` : ''}
      </p>
      <div className="bw-cols">
        <section className="bw-panel">
          <h2 className="bw-h2">What {child.nickname} gets wrong</h2>
          {mistakes.length === 0
            ? <p className="bw-soft">{days.length ? 'Nothing in the last four weeks.' : 'No words played yet.'}</p>
            : (
              <div className="bw-scroll">
                <table className="bw-table">
                  <thead><tr><th scope="col">Word</th><th scope="col">Wrote</th><th scope="col">When</th><th scope="col">Right since?</th></tr></thead>
                  <tbody>
                    {mistakes.map((mistake, index) => (
                      <tr key={index}>
                        <td><b>{mistake.word}</b></td><td>{mistake.typed}</td><td>{shortDay(mistake.day)}</td>
                        <td>{mistake.rightSince ? <span className="bw-chip bw-chip--good">Yes</span> : <span className="bw-chip">Not yet</span>}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          {days.length > 0 && (
            <div className="bw-row"><button type="button" className="bw-btn" onClick={() => void copy()}>Copy a note for the tutor</button><span role="status">{copied}</span></div>
          )}
        </section>
        <section className="bw-panel">
          <h2 className="bw-h2">Last four weeks</h2>
          {days.length === 0 ? <p className="bw-soft">Each day {child.nickname} plays will show here.</p> : (
            <table className="bw-table">
              <thead><tr><th scope="col">Day</th><th scope="col">Words</th><th scope="col">Right first go</th><th scope="col">Points</th></tr></thead>
              <tbody>
                {days.map((day) => <tr key={day.day}><td>{shortDay(day.day)}</td><td>{day.answers}</td><td>{day.right}</td><td>{day.points}</td></tr>)}
              </tbody>
            </table>
          )}
        </section>
      </div>
    </>
  )
}
