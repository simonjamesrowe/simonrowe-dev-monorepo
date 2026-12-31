import { useState } from 'react';

import { formatDay } from '../components/calendar/eventSummary';
import { briefingChildren } from '../components/dashboard/briefing';
import { DayDots, WeekLines } from '../components/learning/Week';
import { WellDone } from '../components/learning/WellDone';
import { useChildren, useLearning, useLearningDetail, useWeeklyEmail } from '../hooks/api';
import { useActiveFamily } from '../hooks/useMembership';
import type { BriefingChild } from '../components/dashboard/briefing';
import type { LearningDetail, LearningView } from '../types/learning';

/** How each linked child is getting on in the learning game. */
const LearningPage = () => {
  const { familyId } = useActiveFamily();
  const learning = useLearning(familyId);
  const { data: children = [], isLoading } = useChildren(familyId);
  const [chosen, setChosen] = useState<string | null>(null);
  const linked = briefingChildren(children).filter((child) =>
    learning.data?.children.some((each) => each.childId === child.id),
  );
  const child = linked.find((each) => each.id === chosen) ?? linked[0];

  let body;
  if (learning.isError) {
    body = <p className="document-callout document-callout--rose" role="alert">This didn&apos;t load. Refresh the page to try again.</p>;
  } else if (!familyId || !learning.data || isLoading) {
    body = <p className="document-muted">Loading…</p>;
  } else if (!child) {
    body = (
      <p className="document-muted">
        No child is linked to the learning game yet. Whoever set the game up can link them, in its Settings.
      </p>
    );
  } else {
    body = (
      <>
        {linked.length > 1 && (
          <div className="learning-tabs" role="group" aria-label="Child">
            {linked.map((each) => (
              <button
                key={each.id}
                type="button"
                className={`learning-tab learning-tab--tone-${each.tone}`}
                aria-pressed={each.id === child.id}
                onClick={() => setChosen(each.id)}
              >
                {each.firstName}
              </button>
            ))}
          </div>
        )}
        {/* Keyed, so a half-written message never moves to the other child. */}
        <ChildLearning key={child.id} familyId={familyId} child={child} />
        <Foot familyId={familyId} learning={learning.data} />
      </>
    );
  }
  return (
    <main className="learning-page">
      <h1 className="learning-page__title">Learning</h1>
      {body}
    </main>
  );
};

function ChildLearning({ familyId, child }: { familyId: string; child: BriefingChild }) {
  const { data, isError } = useLearningDetail(familyId, child.id);
  if (isError) {
    return <p className="document-callout document-callout--rose" role="alert">This didn&apos;t load. Refresh the page to try again.</p>;
  }
  if (!data) return <p className="document-muted">Loading…</p>;
  return (
    <>
      <section className="cp-brief__section" aria-labelledby="learning-week">
        <div className="cp-brief__section-head">
          <h2 id="learning-week" className="cp-brief__section-title">This week</h2>
          <DayDots days={data.week.days} tone={child.tone} />
        </div>
        <div className="learning-panel">
          <WeekLines week={data.week} />
          <WellDone familyId={familyId} childId={child.id} name={child.firstName} />
        </div>
      </section>
      <Known known={data.known} child={child} />
      <Tricky missed={data.missed} name={child.firstName} />
      {data.papers.length > 0 && <Papers papers={data.papers} />}
    </>
  );
}

function Known({ known, child }: { known: LearningDetail['known']; child: BriefingChild }) {
  return (
    <section className="cp-brief__section" aria-labelledby="learning-known">
      <h2 id="learning-known" className="cp-brief__section-title">What {child.firstName} knows so far</h2>
      <ul className={`learning-panel learning-bars learning-bars--tone-${child.tone}`}>
        {known.map((subject) => (
          <li key={subject.subject}>
            <span>{subject.subject}</span>
            <span className="learning-bars__track" aria-hidden="true">
              <span style={{ width: `${subject.total > 0 ? Math.min(100, (subject.got / subject.total) * 100) : 0}%` }} />
            </span>
            <small>{subject.got} of {subject.total} {subject.of}</small>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Tricky({ missed, name }: { missed: LearningDetail['missed']; name: string }) {
  return (
    <section className="cp-brief__section" aria-labelledby="learning-tricky">
      <h2 id="learning-tricky" className="cp-brief__section-title">Finding tricky</h2>
      {missed.length === 0 ? (
        <p className="cp-brief__empty">Nothing {name} hasn&apos;t since got right.</p>
      ) : (
        <div className="learning-panel">
          <table className="learning-table">
            <thead>
              <tr><th scope="col">Question</th><th scope="col">Put</th><th scope="col">Answer</th></tr>
            </thead>
            <tbody>
              {missed.map((each, index) => (
                <tr key={index}>
                  <td>{each.question}</td>
                  <td data-label="Put">{each.put || 'Nothing'}</td>
                  <td data-label="Answer"><strong>{each.answer}</strong></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

function Papers({ papers }: { papers: LearningDetail['papers'] }) {
  return (
    <section className="cp-brief__section" aria-labelledby="learning-papers">
      <h2 id="learning-papers" className="cp-brief__section-title">SATs practice papers</h2>
      <ul className="learning-panel learning-papers">
        {papers.map((paper) => (
          <li key={paper.id}>
            <span>{paper.title}{paper.full ? '' : ', short'}</span>
            <strong>{paper.right} out of {paper.total}</strong>
            <small>{formatDay(paper.day)}</small>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Foot({ familyId, learning }: { familyId: string; learning: LearningView }) {
  const email = useWeeklyEmail(familyId);
  return (
    <section className="cp-brief__section learning-foot" aria-label="Email and the game">
      <label className="cp-check">
        <input
          type="checkbox"
          checked={email.isPending ? email.variables : learning.weeklyEmail}
          disabled={email.isPending}
          onChange={(event) => email.mutate(event.target.checked)}
        />
        <span>
          <span className="cp-check__label">Email me every Sunday</span>
          <span className="cp-check__hint">How the week went, at 6pm, in weeks when somebody played. Only changes it for you.</span>
        </span>
      </label>
      {email.isError && <p className="expense-field__error" role="alert">That wasn&apos;t saved. Try again.</p>}
      {learning.gameUrl && (
        <a className="cp-button cp-button--primary" href={learning.gameUrl} target="_blank" rel="noopener noreferrer">
          Open the game
        </a>
      )}
    </section>
  );
}

export default LearningPage;
