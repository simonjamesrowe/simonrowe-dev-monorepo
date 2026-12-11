import { Check, Pencil } from 'lucide-react';
import { useState } from 'react';

import type { Family } from '../../lib/api/client';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import { formatLongDate } from '../../lib/formatters/date';

import { TimeZonePicker } from './TimeZonePicker';
import { describeZone } from './timeZones';

export type FamilyDetailsUpdate = { name?: string; timeZone?: string };

interface FamilyDetailsCardProps {
  family: Family;
  /** Without it the details are shown and nothing can be changed. */
  onSave?: (updates: FamilyDetailsUpdate) => Promise<unknown>;
}

/**
 * The family's name and time zone, read-only until Edit turns them into fields in place. Save
 * sends only what changed: the API reads an omitted field as "leave it", so sending both every
 * time would quietly undo a change the other parent made while this form was open.
 */
export function FamilyDetailsCard({ family, onSave }: FamilyDetailsCardProps) {
  const [editing, setEditing] = useState(false);
  const [name, setName] = useState(family.name);
  const [timeZone, setTimeZone] = useState(family.timeZone);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const startEditing = () => {
    setName(family.name);
    setTimeZone(family.timeZone);
    setError(null);
    setEditing(true);
  };
  const cancel = () => {
    setEditing(false);
    setError(null);
  };

  const trimmedName = name.trim();
  const updates: FamilyDetailsUpdate = {};
  if (trimmedName !== family.name) updates.name = trimmedName;
  if (timeZone !== family.timeZone) updates.timeZone = timeZone;
  const dirty = Object.keys(updates).length > 0;

  const save = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!onSave || !dirty || !trimmedName) return;
    setSaving(true);
    setError(null);
    try {
      await onSave(updates);
      setEditing(false);
    } catch (failure) {
      setError(apiErrorMessage(failure, 'The changes could not be saved. Try again.'));
    } finally {
      setSaving(false);
    }
  };

  if (!editing) {
    return (
      <section className="cp-settings__card" aria-labelledby="family-details-title">
        <header className="cp-settings__card-head">
          <div>
            <h3 id="family-details-title" className="cp-settings__card-title">
              Family details
            </h3>
            {onSave && <p className="cp-settings__card-sub">Either parent can change these.</p>}
          </div>
          {onSave && (
            <button type="button" className="cp-button cp-button--secondary cp-button--sm" onClick={startEditing}>
              <Pencil size={14} aria-hidden="true" />
              Edit
            </button>
          )}
        </header>
        <dl className="cp-settings__facts">
          <div className="cp-settings__fact">
            <dt>Family name</dt>
            <dd>{family.name}</dd>
          </div>
          <div className="cp-settings__fact">
            <dt>Time zone</dt>
            <dd>{describeZone(family.timeZone)}</dd>
          </div>
          <div className="cp-settings__fact">
            <dt>Created</dt>
            <dd>{formatLongDate(family.createdAt)}</dd>
          </div>
        </dl>
      </section>
    );
  }

  return (
    <section className="cp-settings__card" aria-labelledby="family-details-title">
      <header className="cp-settings__card-head">
        <div>
          <h3 id="family-details-title" className="cp-settings__card-title">
            Family details
          </h3>
          <p className="cp-settings__card-sub">The other parent sees a change straight away.</p>
        </div>
      </header>
      <form
        className="cp-settings__form"
        aria-label="Edit family details"
        onSubmit={(event) => void save(event)}
        onKeyDown={(event) => {
          if (event.key === 'Escape') cancel();
        }}
      >
        <div className="document-field">
          <label htmlFor="family-details-name">Family name</label>
          <input
            id="family-details-name"
            type="text"
            maxLength={100}
            required
            value={name}
            onChange={(event) => setName(event.target.value)}
          />
        </div>
        <div className="document-field">
          <label htmlFor="family-details-zone">Time zone</label>
          <TimeZonePicker
            id="family-details-zone"
            value={timeZone}
            onChange={setTimeZone}
            describedBy="family-details-zone-hint"
          />
          <p id="family-details-zone-hint" className="cp-settings__hint">
            CoParent uses this to work out what “today” means, for Quick add and expense dates. The
            calendar always shows times in each person’s own device time zone.
          </p>
        </div>
        {error && (
          <p className="cp-settings__error" role="alert">
            {error}
          </p>
        )}
        <div className="cp-settings__actions">
          <button type="submit" className="cp-button cp-button--primary" disabled={!dirty || !trimmedName || saving}>
            <Check size={16} aria-hidden="true" />
            {saving ? 'Saving…' : 'Save changes'}
          </button>
          <button type="button" className="cp-button cp-button--quiet" onClick={cancel} disabled={saving}>
            Cancel
          </button>
        </div>
      </form>
    </section>
  );
}
