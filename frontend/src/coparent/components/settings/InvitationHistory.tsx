import { Printer } from 'lucide-react';
import { useRef } from 'react';

import { useInvitationHistory } from '../../hooks/api';
import type { InvitationHistory as History, InvitationHistoryEntry } from '../../lib/api/client';
import { formatLongDate, formatTime } from '../../lib/formatters/date';
import { printSection } from '../../lib/print/printSection';

const DAY_MS = 24 * 60 * 60 * 1000;

/** Always the full date: this is a record, read later and printed, so never "Today". */
const stamp = (value: string) => `${formatLongDate(value)}, ${formatTime(value)}`;

/** What each kind of entry says, in the parent's words. */
function describe(entry: InvitationHistoryEntry, index: number): { title: string; detail?: string } {
  switch (entry.action) {
    case 'create':
      return { title: index === 0 ? 'Invited' : 'Invited again', detail: entry.email ? `to ${entry.email}` : undefined };
    case 'resend':
      return { title: 'Resent', detail: entry.email ? `to ${entry.email}` : undefined };
    case 'change-email':
      return {
        title: 'Moved to a new address',
        detail: entry.previousEmail ? `${entry.email} (was ${entry.previousEmail})` : (entry.email ?? undefined),
      };
    case 'copy-link':
      return { title: 'You copied the link', detail: 'to send it yourself' };
    case 'opened':
      return { title: 'Someone opened the link' };
    case 'cancel':
      return { title: 'Cancelled' };
    case 'accept':
      return { title: 'Joined' };
    default:
      return { title: entry.action };
  }
}

const DELIVERY: Record<string, { label: string; tone: string }> = {
  sent: { label: 'Emailed', tone: 'teal' },
  'not-sent': { label: 'Not emailed', tone: 'grey' },
  failed: { label: 'Email failed', tone: 'rose' },
};

const plural = (count: number, one: string, many: string) => `${count} ${count === 1 ? one : many}`;

/** "11 invitations since Thu 8 Oct (66 days)". */
function summaryLine(history: History, now: Date): string {
  const { counts, firstSentAt } = history;
  const since = firstSentAt
    ? ` since ${formatLongDate(firstSentAt)} (${plural(Math.max(1, Math.round((now.getTime() - new Date(firstSentAt).getTime()) / DAY_MS)), 'day', 'days')})`
    : '';
  return `${plural(counts.invitations, 'invitation', 'invitations')}${since}`;
}

/**
 * One invitation's history: how many times it was sent and how many of those were really
 * emailed, the links copied, the times it was opened, and a dated timeline that prints on its
 * own as a record. Only rendered for the parent who may resend the invitation.
 */
export function InvitationHistory({ invitationId, now = new Date() }: { invitationId: string; now?: Date }) {
  const { data: history, isLoading, isError } = useInvitationHistory(invitationId);
  const sectionRef = useRef<HTMLDivElement>(null);

  if (isLoading) return <p className="cp-settings__meta">Loading invitation history…</p>;
  if (isError || !history) return <p className="cp-settings__meta">The invitation history could not be loaded.</p>;

  const { counts } = history;
  const joined = history.status === 'accepted';
  let sends = 0;

  return (
    <div className="cp-invite-history" ref={sectionRef} aria-label="Invitation history">
      <p className="cp-invite-history__print-title">Invitation history: {history.email}</p>
      <dl className="cp-invite-history__stats">
        <div className="cp-invite-history__stat">
          <dt>Invitations sent</dt>
          <dd>{counts.invitations}</dd>
        </div>
        <div className="cp-invite-history__stat">
          <dt>Actually emailed</dt>
          <dd>{counts.emailed}</dd>
        </div>
        {counts.notEmailed + counts.failed > 0 && (
          <div className="cp-invite-history__stat cp-invite-history__stat--warn">
            <dt>Never left CoParent</dt>
            <dd>{counts.notEmailed + counts.failed}</dd>
          </div>
        )}
        <div className="cp-invite-history__stat">
          <dt>Links you copied</dt>
          <dd>{counts.linksCopied}</dd>
        </div>
      </dl>
      <p className="cp-invite-history__summary">
        {summaryLine(history, now)}.{' '}
        {history.lastEmailedAt ? `Last emailed ${stamp(history.lastEmailedAt)}. ` : 'Never emailed. '}
        {joined ? 'Joined.' : 'Not joined yet.'}{' '}
        {history.lastOpenedAt
          ? `Link last opened ${stamp(history.lastOpenedAt)}.`
          : 'No record of the link being opened.'}
      </p>
      <details className="cp-invite-history__details">
        <summary>Full history · {plural(history.entries.length, 'entry', 'entries')}</summary>
        <ol className="cp-invite-history__timeline">
          {history.entries.map((entry, index) => {
            const isSend = entry.delivery != null;
            const { title, detail } = describe(entry, isSend ? sends++ : 1);
            const delivery = entry.delivery ? DELIVERY[entry.delivery] : undefined;
            return (
              <li key={`${entry.at}-${index}`} className="cp-invite-history__entry">
                <time dateTime={entry.at}>{stamp(entry.at)}</time>
                <span className="cp-invite-history__what">
                  {title}
                  {detail && <small>{detail}</small>}
                </span>
                {delivery && (
                  <span
                    className={`cp-settings__chip cp-settings__chip--${delivery.tone}`}
                    title={entry.inferred ? 'Worked out from when CoParent email was switched on' : undefined}
                  >
                    {delivery.label}
                  </span>
                )}
              </li>
            );
          })}
        </ol>
        <p className="cp-invite-history__note">
          &ldquo;Emailed&rdquo; means the mail service accepted the email, not that it was read.
          &ldquo;Not emailed&rdquo; means it was saved but no email went out: CoParent email was
          switched off until 20 November 2026. Openings of the link are recorded from December 2026.
        </p>
      </details>
      <button
        type="button"
        className="cp-button cp-button--secondary cp-button--sm cp-invite-history__print"
        onClick={() => printSection(sectionRef.current)}
      >
        <Printer size={14} aria-hidden="true" /> Print or save as PDF
      </button>
    </div>
  );
}
