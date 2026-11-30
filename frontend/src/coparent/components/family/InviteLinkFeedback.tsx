import { formatDate } from '../../lib/formatters/date';

import type { CopyState } from './copyInviteLink';
import { inviteMessage } from './copyInviteLink';

/** The outcome of a copy, always naming the email address the link is for. */
export function InviteLinkFeedback({
  state,
  onDismiss,
}: {
  state: CopyState;
  onDismiss: () => void;
}) {
  if (state.kind === 'idle') return null;
  if (state.kind === 'error') {
    return (
      <p className="invite-link invite-link--error" role="alert">
        {state.message}
      </p>
    );
  }
  const { link } = state;
  return (
    <div className="invite-link" role="status">
      <p className="invite-link__text">
        {state.kind === 'copied' ? 'Invite link copied. ' : 'Copy this message and send it: '}
        It only works for <strong>{link.email}</strong>, so they need to sign in, or create
        their account, with that address. It expires {formatDate(link.expiresAt)}, and resending
        the invitation replaces it.
      </p>
      {state.kind === 'manual' && (
        <textarea
          className="invite-link__message"
          aria-label="Invitation message"
          readOnly
          rows={4}
          value={inviteMessage(link)}
          onFocus={(event) => event.currentTarget.select()}
        />
      )}
      <button type="button" className="invite-link__dismiss" onClick={onDismiss}>
        Done
      </button>
    </div>
  );
}
