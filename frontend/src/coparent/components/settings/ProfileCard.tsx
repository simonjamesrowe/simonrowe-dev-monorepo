import { Check, Pencil } from 'lucide-react';
import { useState } from 'react';

import { apiErrorMessage } from '../../lib/api/errorMessage';

interface ProfileCardProps {
  fullName: string;
  email: string;
  onSaveName: (fullName: string) => Promise<unknown>;
}

/**
 * The signed-in parent's name, which is all CoParent stores about them. Email always comes from
 * the account they sign in with, so it is shown and never edited; there is no phone number or
 * notification setting behind the API, so offering one would accept a change and discard it.
 */
export function ProfileCard({ fullName, email, onSaveName }: ProfileCardProps) {
  const [editing, setEditing] = useState(false);
  const [name, setName] = useState(fullName);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const trimmed = name.trim();

  const save = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!trimmed || trimmed === fullName) return;
    setSaving(true);
    setError(null);
    try {
      await onSaveName(trimmed);
      setEditing(false);
    } catch (failure) {
      setError(apiErrorMessage(failure, 'Your name could not be saved. Try again.'));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section className="cp-settings__card" aria-labelledby="profile-title">
      <header className="cp-settings__card-head">
        <div>
          <h3 id="profile-title" className="cp-settings__card-title">
            About you
          </h3>
          <p className="cp-settings__card-sub">How you appear to everyone else in the family.</p>
        </div>
        {!editing && (
          <button
            type="button"
            className="cp-button cp-button--secondary cp-button--sm"
            onClick={() => {
              setName(fullName);
              setError(null);
              setEditing(true);
            }}
          >
            <Pencil size={14} aria-hidden="true" />
            Edit
          </button>
        )}
      </header>
      {editing ? (
        <form
          className="cp-settings__form"
          aria-label="Edit your name"
          onSubmit={(event) => void save(event)}
          onKeyDown={(event) => {
            if (event.key === 'Escape') setEditing(false);
          }}
        >
          <div className="document-field">
            <label htmlFor="profile-name">Name</label>
            <input
              id="profile-name"
              type="text"
              maxLength={100}
              required
              value={name}
              onChange={(event) => setName(event.target.value)}
            />
          </div>
          <div className="document-field">
            <label htmlFor="profile-email">Email</label>
            <input id="profile-email" type="email" value={email} readOnly aria-describedby="profile-email-hint" />
            <p id="profile-email-hint" className="cp-settings__hint">
              Your email comes from the account you sign in with.
            </p>
          </div>
          {error && (
            <p className="cp-settings__error" role="alert">
              {error}
            </p>
          )}
          <div className="cp-settings__actions">
            <button
              type="submit"
              className="cp-button cp-button--primary"
              disabled={!trimmed || trimmed === fullName || saving}
            >
              <Check size={16} aria-hidden="true" />
              {saving ? 'Saving…' : 'Save changes'}
            </button>
            <button type="button" className="cp-button cp-button--quiet" onClick={() => setEditing(false)} disabled={saving}>
              Cancel
            </button>
          </div>
        </form>
      ) : (
        <dl className="cp-settings__facts">
          <div className="cp-settings__fact">
            <dt>Name</dt>
            <dd>{fullName}</dd>
          </div>
          <div className="cp-settings__fact">
            <dt>Email</dt>
            <dd>{email || 'Not known'}</dd>
          </div>
        </dl>
      )}
    </section>
  );
}
