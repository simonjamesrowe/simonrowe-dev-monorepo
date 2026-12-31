import { Fragment } from 'react';

import type { LearningWeek } from '../../types/learning';

const DAYS = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];

/** A square for each day of the week, filled on the days they played. */
export function DayDots({ days, tone }: { days: boolean[]; tone: number }) {
  const played = DAYS.filter((_, index) => days[index]);
  return (
    <div
      className={`learning-days learning-days--tone-${tone}`}
      role="img"
      aria-label={played.length > 0 ? `Played on ${played.join(', ')}` : 'Has not played this week'}
    >
      {DAYS.map((day, index) => (
        <span key={day} className={days[index] ? 'is-on' : undefined}>
          {day[0]}
        </span>
      ))}
    </div>
  );
}

/** The server's sentences about the week, with `**` drawn as bold. */
export function WeekLines({ week }: { week: LearningWeek }) {
  return (
    <div className="learning-lines">
      {week.lines.map((line) => (
        <p key={line}>
          {line.split('**').map((part, index) => (
            <Fragment key={index}>{index % 2 === 1 ? <strong>{part}</strong> : part}</Fragment>
          ))}
        </p>
      ))}
    </div>
  );
}
