import { useCallback, useState } from 'react';

import type { Invitation, InvitationLink, InvitationStatus, ParentRole } from '../../lib/api/client';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import { formatLongDate } from '../../lib/formatters/date';
import { ChangeInviteEmailForm } from '../family/ChangeInviteEmailForm';
import { useCopyInviteLink } from '../family/copyInviteLink';
import { InviteLinkFeedback } from '../family/InviteLinkFeedback';

/**
 * The actions an invitation not yet accepted offers, with the copy's outcome below: a pending
 * one can be resent, copied, sent to a new address or cancelled; an expired one resent or sent
 * to a new address; a cancelled one only sent to a new address, which re-opens it for the same
 * person rather than inviting someone new.
 */
function InviteActions({
  invitation,
  onResend,
  onCancel,
  onGetLink,
  onChangeEmail,
}: {
  invitation: Invitation;
  onResend?: (invitationId: string) => void;
  onCancel?: (invitationId: string) => void;
  onGetLink?: (invitationId: string) => Promise<InvitationLink>;
  onChangeEmail?: (invitationId: string, email: string) => Promise<unknown>;
}) {
  const invitationId = invitation.id;
  const pendingInvite = invitation.status === 'pending';
  const getLink = useCallback(
    () => (onGetLink ? onGetLink(invitationId) : Promise.reject(new Error('No link available'))),
    [onGetLink, invitationId],
  );
  const { copy, pending, state, dismiss } = useCopyInviteLink(getLink);
  const [changingEmail, setChangingEmail] = useState(false);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const resend = invitation.status !== 'canceled' ? onResend : undefined;
  const getInviteLink = pendingInvite ? onGetLink : undefined;
  const cancel = pendingInvite ? onCancel : undefined;
  if (!resend && !getInviteLink && !cancel && !onChangeEmail) return null;
  return (
    <div className="cp-settings__invite-actions">
      {changingEmail && onChangeEmail ? (
        <ChangeInviteEmailForm
          currentEmail={invitation.email}
          onSubmit={(email) => onChangeEmail(invitationId, email)}
          onDone={(email) => {
            setChangingEmail(false);
            if (email) setSentTo(email);
          }}
        />
      ) : (
        <div className="cp-settings__actions">
          {resend && (
            <button
              type="button"
              onClick={() => resend(invitationId)}
              className="cp-button cp-button--secondary cp-button--sm"
            >
              Resend invitation
            </button>
          )}
          {getInviteLink && (
            <button
              type="button"
              onClick={() => void copy()}
              disabled={pending}
              className="cp-button cp-button--secondary cp-button--sm"
            >
              {pending ? 'Copying…' : 'Copy invite link'}
            </button>
          )}
          {onChangeEmail && (
            <button
              type="button"
              onClick={() => {
                setSentTo(null);
                setChangingEmail(true);
              }}
              className="cp-button cp-button--secondary cp-button--sm"
            >
              {invitation.status === 'canceled' ? 'Invite at a new address' : 'Change email'}
            </button>
          )}
          {cancel && (
            <button
              type="button"
              onClick={() => cancel(invitationId)}
              className="cp-button cp-button--danger cp-button--sm"
            >
              Cancel invitation
            </button>
          )}
        </div>
      )}
      {sentTo && (
        <p role="status" className="invite-email-form__hint">
          A new invitation is on its way to {sentTo}.
        </p>
      )}
      <InviteLinkFeedback state={state} onDismiss={dismiss} />
    </div>
  );
}

const STATUS: Record<InvitationStatus, { label: string; tone: string }> = {
  pending: { label: 'Pending', tone: 'amber' },
  accepted: { label: 'Accepted', tone: 'teal' },
  expired: { label: 'Expired', tone: 'grey' },
  canceled: { label: 'Cancelled', tone: 'rose' },
};

interface CoParentInvitationsProps {
  familyId: string;
  /** The family's co-parent invitations (viewers' are on their own rows in Family viewers). */
  invitations: Invitation[];
  /** Without it (a co-parent, who may not invite one) the invitation form is not shown. */
  onInvite?: (familyId: string, email: string, role: ParentRole, name?: string) => Promise<unknown> | void;
  onResend?: (invitationId: string) => void;
  onCancel?: (invitationId: string) => void;
  /** Fetches a pending invitation's link to pass on by hand. Without it, no Copy button. */
  onGetLink?: (invitationId: string) => Promise<InvitationLink>;
  /**
   * Sends a co-parent's invitation to a different address, keeping the person it reserved.
   * Without it (a co-parent, who may not invite one) the action is not offered.
   */
  onChangeEmail?: (invitationId: string, email: string) => Promise<unknown>;
  /**
   * The invitation's history, shown under it. Without it (a co-parent, who may not read the
   * history of an invitation they cannot resend) nothing is shown.
   */
  historyFor?: (invitationId: string) => React.ReactNode;
}

/** Co-parent invitations: the form to send one, and every one sent with what it still offers. */
export function CoParentInvitations({
  familyId,
  invitations,
  onInvite,
  onResend,
  onCancel,
  onGetLink,
  onChangeEmail,
  historyFor,
}: CoParentInvitationsProps) {
  const [inviteEmail, setInviteEmail] = useState('');
  const [inviteName, setInviteName] = useState('');
  const [inviteRole, setInviteRole] = useState<ParentRole>('co-parent');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleInvite = async (event: React.FormEvent) => {
    event.preventDefault();
    const normalizedEmail = inviteEmail.trim();
    if (!onInvite || !normalizedEmail) return;
    setSending(true);
    setError(null);
    try {
      await onInvite(familyId, normalizedEmail, inviteRole, inviteName.trim() || undefined);
      setInviteEmail('');
      setInviteName('');
      setInviteRole('co-parent');
    } catch (failure) {
      setError(apiErrorMessage(failure, 'The invitation could not be sent. Try again.'));
    } finally {
      setSending(false);
    }
  };

  return (
    <section className="cp-settings__card" aria-labelledby="coparent-invitations-title">
      <header className="cp-settings__card-head">
        <div>
          <h3 id="coparent-invitations-title" className="cp-settings__card-title">
            Co-parent invitations
          </h3>
          <p className="cp-settings__card-sub">Each invitation link works for seven days.</p>
        </div>
      </header>

      {onInvite && (
        <form className="cp-settings__form cp-settings__inset" aria-label="Invite a co-parent" onSubmit={(event) => void handleInvite(event)}>
          <div className="cp-settings__grid">
            <div className="document-field cp-settings__grid-wide">
              <label htmlFor="family-invite-name">Their name (optional)</label>
              <input
                id="family-invite-name"
                type="text"
                maxLength={100}
                value={inviteName}
                onChange={(e) => setInviteName(e.target.value)}
                placeholder="How expenses should name them until they join"
              />
            </div>
            <div className="document-field">
              <label htmlFor="family-invite-email">Email</label>
              <input
                id="family-invite-email"
                type="email"
                value={inviteEmail}
                onChange={(e) => setInviteEmail(e.target.value)}
                placeholder="coparent@example.com"
              />
            </div>
            <div className="document-field">
              <label htmlFor="family-invite-role">Role</label>
              <select id="family-invite-role" value={inviteRole} onChange={(e) => setInviteRole(e.target.value as ParentRole)}>
                <option value="co-parent">Co-parent</option>
                <option value="primary">Primary</option>
              </select>
            </div>
          </div>
          {error && (
            <p className="cp-settings__error" role="alert">
              {error}
            </p>
          )}
          <div className="cp-settings__actions">
            <button type="submit" disabled={!inviteEmail.trim() || sending} className="cp-button cp-button--primary">
              {sending ? 'Sending…' : 'Send invitation'}
            </button>
          </div>
        </form>
      )}

      {invitations.length === 0 ? (
        <p className="cp-settings__muted cp-settings__pad">
          No invitations sent. Invite your co-parent to share the calendar, messages and expenses.
        </p>
      ) : (
        <ul className="cp-settings__rows" aria-label="Co-parent invitations">
          {invitations.map((invite) => {
            const status = STATUS[invite.status];
            return (
              <li key={invite.id} className="cp-settings__row cp-settings__row--stack">
                <div className="cp-settings__row-line">
                  <div className="cp-settings__who">
                    <p className="cp-settings__name">{invite.email}</p>
                    <p className="cp-settings__meta">Sent {formatLongDate(invite.sentAt)}</p>
                  </div>
                  <span className={`cp-settings__chip cp-settings__chip--${status.tone}`}>{status.label}</span>
                  <span className={`cp-settings__chip ${invite.role === 'primary' ? 'cp-settings__chip--teal' : 'cp-settings__chip--violet'}`}>
                    {invite.role === 'primary' ? 'Primary' : 'Co-parent'}
                  </span>
                </div>
                {invite.status !== 'accepted' && (
                  <InviteActions
                    invitation={invite}
                    onResend={onResend}
                    onCancel={onCancel}
                    onGetLink={onGetLink}
                    onChangeEmail={onChangeEmail}
                  />
                )}
                {invite.status === 'accepted' && invite.acceptedAt && (
                  <p className="cp-settings__meta">Accepted {formatLongDate(invite.acceptedAt)}</p>
                )}
                {historyFor?.(invite.id)}
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
