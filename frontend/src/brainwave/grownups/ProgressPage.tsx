import { useState } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'

import { Results } from '../sats/SatsPage'
import { setChildToken } from '../session'
import { SkillState } from '../skills/SkillsPage'
import { MathsText } from '../skills/Written'
import { plural, tutorNote } from '../text'
import type { CourseProgress, Family, FamilyChild, Progress } from '../types'
import { Loading, Problem } from '../ui'
import { shortDay, useChildTabs, useFamilyApi } from './family'
import { SendPraise } from './SendPraise'

export function ProgressPage({ family }: { family: Family }) {
  const api = useFamilyApi()
  const { child, tabs } = useChildTabs(family.children)
  const progress = useQuery({ queryKey: ['progress', child.id], queryFn: () => api.progress(child.id), refetchOnMount: 'always' })
  return (
    <>
      <div className="bw-row"><h1 className="bw-h1 bw-grow">How {child.nickname} is getting on</h1>{tabs}</div>
      <Actions key={`actions-${child.id}`} child={child} canSave={family.owned !== null} />
      <SendPraise key={`praise-${child.id}`} child={child} />
      {progress.data
        ? <Shown key={child.id} child={child} progress={progress.data} />
        : progress.error ? <Problem error={progress.error} onRetry={() => void progress.refetch()} /> : <Loading />}
    </>
  )
}

function Shown({ child, progress }: { child: FamilyChild; progress: Progress }) {
  const [copied, setCopied] = useState('')
  const { need, got, shiny, days, mistakes, maths, grammar, reading, papers } = progress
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
        Spelling: {got + shiny} words known, {shiny} of them still known two weeks later. {need ? `${plural(need, 'word')} met but not right yet.` : ''}
        <br />Maths: {maths.skills.got} of {maths.skills.total} skills known.
        <br />Grammar: {grammar.skills.got} of {grammar.skills.total} skills known.
        <br />Reading: {plural(reading.read, 'story', 'stories')} read, {reading.finished} with every question right.
      </p>
      <div className="bw-cols">
        <section className="bw-panel">
          <h2 className="bw-h2">Spellings {child.nickname} gets wrong</h2>
          {mistakes.length === 0
            ? <p className="bw-soft">Nothing in the last four weeks.</p>
            : (
              <div className="bw-scroll">
                <table className="bw-table">
                  <thead><tr><th scope="col">Word</th><th scope="col">Wrote</th><th scope="col">When</th><th scope="col">Right since?</th></tr></thead>
                  <tbody>
                    {mistakes.map((mistake, index) => (
                      <tr key={index}>
                        <td><b>{mistake.word}</b></td><td>{mistake.typed}</td><td className="bw-day">{shortDay(mistake.day)}</td>
                        <td>{mistake.rightSince ? <span className="bw-chip bw-chip--good">Yes</span> : <span className="bw-chip">Not yet</span>}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
        </section>
        <section className="bw-panel">
          <h2 className="bw-h2">Last four weeks</h2>
          {days.length === 0 ? <p className="bw-soft">Each day {child.nickname} plays will show here.</p> : (
            <table className="bw-table">
              <thead><tr><th scope="col">Day</th><th scope="col">Answers</th><th scope="col">Right first go</th><th scope="col">Points</th></tr></thead>
              <tbody>
                {days.map((day) => <tr key={day.day}><td className="bw-day">{shortDay(day.day)}</td><td>{day.answers}</td><td>{day.right}</td><td>{day.points}</td></tr>)}
              </tbody>
            </table>
          )}
          {days.length > 0 && (
            <div className="bw-row"><button type="button" className="bw-btn" onClick={() => void copy()}>Copy a note for the tutor</button><span role="status">{copied}</span></div>
          )}
        </section>
      </div>
      <Skills child={child} name="Maths" course={maths} />
      <Skills child={child} name="Grammar" course={grammar} />
      <Reading child={child} reading={reading} />
      {papers.length > 0 && (
        <section className="bw-panel">
          <h2 className="bw-h2">SATs practice papers</h2>
          <p className="bw-soft">Our own questions, one mark each, at the real papers’ pace. These aren’t real SATs scores.</p>
          <Results results={papers} />
        </section>
      )}
    </>
  )
}

/** Opens the game as the child would see it, and saves everything held about them. */
function Actions({ child, canSave }: { child: FamilyChild; canSave: boolean }) {
  const api = useFamilyApi()
  const navigate = useNavigate()
  const trying = useMutation({
    mutationFn: () => api.tryAs(child.id),
    onSuccess: ({ token }) => {
      setChildToken(token)
      navigate('/')
    },
  })
  const saving = useMutation({
    mutationFn: () => api.download(child.id),
    onSuccess: (file) => {
      const link = document.createElement('a')
      link.href = URL.createObjectURL(file)
      link.download = `${child.nickname}.zip`
      link.click()
      URL.revokeObjectURL(link.href)
    },
  })
  const failed = trying.error ?? saving.error
  return (
    <>
      <div className="bw-row bw-actions">
        <button type="button" className="bw-btn" disabled={trying.isPending} onClick={() => trying.mutate()}>See what {child.nickname} sees</button>
        <span className="bw-soft bw-grow">Play anything you like. It’s a copy, so {child.nickname}’s words, points and league stay as they are.</span>
        {canSave && <button type="button" className="bw-btn bw-btn--line" disabled={saving.isPending} onClick={() => saving.mutate()}>Download {child.nickname}’s data</button>}
      </div>
      {failed && <Problem error={failed} />}
    </>
  )
}

function Skills({ child, name, course: { skills, mistakes } }: { child: FamilyChild; name: string; course: CourseProgress }) {
  const started = skills.strands.map((strand) => ({ ...strand, skills: strand.skills.filter((skill) => skill.started) }))
    .filter((strand) => strand.skills.length > 0)
  return (
    <div className="bw-cols">
      <section className="bw-panel">
        <h2 className="bw-h2">{name} {child.nickname} gets wrong</h2>
        {mistakes.length === 0 ? <p className="bw-soft">Nothing in the last four weeks.</p> : (
          <div className="bw-scroll">
            <table className="bw-table">
              <thead><tr><th scope="col">Question</th><th scope="col">Put</th><th scope="col">Answer</th><th scope="col">When</th><th scope="col">Right since?</th></tr></thead>
              <tbody>
                {mistakes.map((mistake, index) => (
                  <tr key={index}>
                    <td><span className="bw-soft">{mistake.skill}</span><br /><MathsText text={mistake.question} /></td>
                    <td>{mistake.typed === null ? 'No answer' : <MathsText text={mistake.typed} />}</td>
                    <td><b><MathsText text={mistake.answer} /></b></td><td className="bw-day">{shortDay(mistake.day)}</td>
                    <td>{mistake.rightSince ? <span className="bw-chip bw-chip--good">Yes</span> : <span className="bw-chip">Not yet</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      <section className="bw-panel">
        <h2 className="bw-h2">{name} skills</h2>
        <p className="bw-soft">A skill is known after four out of five right first go, over two days or more.</p>
        {started.length === 0 ? <p className="bw-soft">Each skill {child.nickname} tries will show here.</p> : started.map((strand) => (
          <div key={strand.name}>
            <b>{strand.name}</b>
            <ul className="bw-tried">{strand.skills.map((skill) => <li key={skill.key}>{skill.name} <SkillState skill={skill} /></li>)}</ul>
          </div>
        ))}
      </section>
    </div>
  )
}

function Reading({ child, reading: { skills, mistakes } }: { child: FamilyChild; reading: Progress['reading'] }) {
  return (
    <div className="bw-cols">
      <section className="bw-panel">
        <h2 className="bw-h2">Reading {child.nickname} gets wrong</h2>
        {mistakes.length === 0 ? <p className="bw-soft">Nothing in the last four weeks.</p> : (
          <div className="bw-scroll">
            <table className="bw-table">
              <thead><tr><th scope="col">Question</th><th scope="col">Put</th><th scope="col">Answer</th><th scope="col">When</th><th scope="col">Right since?</th></tr></thead>
              <tbody>
                {mistakes.map((mistake, index) => (
                  <tr key={index}>
                    <td><span className="bw-soft">{mistake.story}. {mistake.skill}</span><br />{mistake.question}</td>
                    <td>{mistake.typed ?? 'No answer'}</td>
                    <td><b>{mistake.answer}</b></td><td className="bw-day">{shortDay(mistake.day)}</td>
                    <td>{mistake.rightSince ? <span className="bw-chip bw-chip--good">Yes</span> : <span className="bw-chip">Not yet</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      <section className="bw-panel">
        <h2 className="bw-h2">Kinds of question</h2>
        {skills.length === 0 ? <p className="bw-soft">Each kind of question {child.nickname} answers will show here.</p> : (
          <table className="bw-table">
            <thead><tr><th scope="col">Last four weeks</th><th scope="col">Asked</th><th scope="col">Right first go</th></tr></thead>
            <tbody>{skills.map((skill) => <tr key={skill.name}><td>{skill.name}</td><td>{skill.asked}</td><td>{skill.right}</td></tr>)}</tbody>
          </table>
        )}
      </section>
    </div>
  )
}
