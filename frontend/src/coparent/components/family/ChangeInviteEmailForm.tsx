import { useId, useState, type FormEvent } from 'react';

import { apiErrorMessage } from '../../lib/api/errorMessage';

/**
 * Sends a co-parent's invitation to a different address. It keeps the person the invitation
 * reserved, so their expenses and custody stay theirs; cancelling and inviting the new address
 * would reserve a second person instead.
 */
export function ChangeInviteEmailForm({
  currentEmail,
  onSubmit,
  onDone,
}: {
  currentEmail: string;
  /** Resolves once the invitation has gone to the new address; rejects with the API error. */
  onSubmit: (email: string) => Promise<unknown>;
  /** Called after a successful send, with the new address, or with nothing when cancelled. */
  onDone: (email?: string) => void;
}) {
  const inputId = useId();
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [pending, setPending] = useState(false);
  const trimmed = email.trim();

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!trimmed || pending) return;
    setPending(true);
    setError(null);
    try {
      await onSubmit(trimmed);
      onDone(trimmed.toLowerCase());
    } catch (failure) {
      setError(apiErrorMessage(failure, 'The invitation could not be sent. Try again.'));
    } finally {
      setPending(false);
    }
  };

  return (
    <form className="invite-email-form" onSubmit={(event) => void submit(event)}>
      <label className="invite-email-form__label" htmlFor={inputId}>
        New email address
      </label>
      <p className="invite-email-form__hint">
        The invitation to {currentEmail} stops working and a new one goes to this address. They
        stay the same person here, so nothing logged for them changes.
      </p>
      <div className="invite-email-form__row">
        <input
          id={inputId}
          className="expense-input"
          type="email"
          autoComplete="off"
          placeholder="name@example.com"
          value={email}
          onChange={(event) => setEmail(event.target.value)}
        />
        <button type="submit" className="cp-button cp-button--primary cp-button--sm" disabled={!trimmed || pending}>
          {pending ? 'Sending…' : 'Send invitation'}
        </button>
        <button type="button" className="cp-button cp-button--secondary cp-button--sm" onClick={() => onDone()}>
          Cancel
        </button>
      </div>
      {error && (
        <p role="alert" className="invite-email-form__error">
          {error}
        </p>
      )}
    </form>
  );
}
