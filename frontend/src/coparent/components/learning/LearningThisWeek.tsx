import type { LearningView } from '../../types/learning';
import type { BriefingChild } from '../dashboard/briefing';

import { DayDots, WeekLines } from './Week';
import { WellDone } from './WellDone';

interface LearningThisWeekProps {
  familyId: string;
  learning: LearningView;
  children: BriefingChild[];
  onSeeEverything: () => void;
}

/** The dashboard's few lines about each child's week in the learning game. */
export function LearningThisWeek({ familyId, learning, children, onSeeEverything }: LearningThisWeekProps) {
  return (
    <section className="cp-brief__section" aria-labelledby="cp-brief-learning">
      <div className="cp-brief__section-head">
        <h2 id="cp-brief-learning" className="cp-brief__section-title">
          Learning this week
        </h2>
        <button type="button" className="cp-brief__link" onClick={onSeeEverything}>
          See everything
        </button>
      </div>
      <ul className="cp-brief__rows">
        {children.map((child) => {
          const week = learning.children.find((each) => each.childId === child.id)?.week;
          return week ? (
            <li key={child.id} className="learning-row">
              <span className={`cp-brief__kid cp-brief__kid--tone-${child.tone}`}>{child.firstName}</span>
              <WeekLines week={week} />
              <DayDots days={week.days} tone={child.tone} />
              <div className="learning-row__send">
                <WellDone familyId={familyId} childId={child.id} name={child.firstName} />
              </div>
            </li>
          ) : null;
        })}
      </ul>
    </section>
  );
}
