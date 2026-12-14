import { CircleAlert, Lock, Paperclip, Pencil, RotateCw, Trash2 } from 'lucide-react';
import { useRef, useState, type FormEvent } from 'react';

import {
  useAddConcernEvidence,
  useCreateConcern,
  useDeleteConcern,
  useRemoveConcernEvidence,
  useUpdateConcern,
} from '../../hooks/api/useConcerns';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import {
  CONCERN_CATEGORIES,
  SOURCE_LABELS,
  categoryLabel,
  type Concern,
  type ConcernContent,
  type ConcernSource,
} from '../../types/concerns';
import { ChildDots } from '../documents/ChildDot';
import { statusOf } from '../documents/documentErrors';
import { DocumentSheet } from '../documents/DocumentSheet';
import { ymdToday, type DocChild } from '../documents/documentText';
import { useToast } from '../ui/ToastProvider';

import {
  ACTION_TAKEN_MAX,
  CATEGORY_MAX,
  CHILD_WORDS_MAX,
  OWN_CATEGORY,
  TITLE_MAX,
  WHAT_HAPPENED_MAX,
  blankValues,
  childNames,
  concernProblem,
  concernRequest,
  formValues,
  happenedText,
  stampText,
  type ConcernFormValues,
} from './concernText';
import { EvidenceItem } from './EvidenceItem';

const FORM_ID = 'concern-form';
const ACCEPT = 'image/*,application/pdf,audio/*,video/*,.heic,.m4a,.amr';

export interface CustodyParent {
  id: string;
  name: string;
}

/**
 * One entry of the concerns log: written, read back, corrected, with its evidence. Corrections
 * keep the earlier words, shown under "Earlier versions", and "Recorded" is the server's time,
 * never the form's.
 */
export function ConcernDrawer({
  open,
  familyId,
  concern,
  children,
  parents,
  custodyOn,
  onClose,
  onCreated,
  onReload,
}: {
  open: boolean;
  familyId: string;
  /** Null to write a new entry. */
  concern: Concern | null;
  children: DocChild[];
  /** Who can be named as having had the children. */
  parents: CustodyParent[];
  /** Who had the children on a YYYY-MM-DD day, by the custody calendar. */
  custodyOn: (ymd: string) => string | null;
  onClose: () => void;
  onCreated: (saved: Concern) => void;
  onReload: () => Promise<Concern | undefined>;
}) {
  const { showToast } = useToast();
  const create = useCreateConcern();
  const update = useUpdateConcern();
  const remove = useDeleteConcern();
  const addEvidence = useAddConcernEvidence();
  const removeEvidence = useRemoveConcernEvidence();
  const [editing, setEditing] = useState(concern === null);
  const [values, setValues] = useState<ConcernFormValues>(() =>
    concern ? formValues(concern.content) : blankValues(new Date(), children));
  const [files, setFiles] = useState<File[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);
  const saving = create.isPending || update.isPending;

  // Who had the children follows the day from the custody calendar until the parent picks.
  const suggested = values.occurredOn ? custodyOn(values.occurredOn) : null;
  const custodyValue = values.custodyChosen ? values.custodyParentId : suggested ?? '';

  const set = <K extends keyof ConcernFormValues>(key: K, value: ConcernFormValues[K]) =>
    setValues((current) => ({ ...current, [key]: value }));

  const nameOfParent = (id: string | null | undefined) => parents.find((parent) => parent.id === id)?.name ?? null;

  const fail = (failure: unknown, fallback: string) => {
    setStale(statusOf(failure) === 409);
    setError(apiErrorMessage(failure, fallback));
  };

  const reload = async () => {
    const latest = await onReload();
    if (!latest) return;
    setValues(formValues(latest.content));
    setError(null);
    setStale(false);
  };

  const save = async (event: FormEvent) => {
    event.preventDefault();
    const problem = concernProblem(values, ymdToday(new Date()));
    if (problem) {
      setError(problem);
      return;
    }
    setError(null);
    setStale(false);
    const details = concernRequest({ ...values, custodyParentId: custodyValue });
    try {
      if (concern) {
        await update.mutateAsync({ familyId, id: concern.id, version: concern.version, details });
        showToast({ variant: 'success', title: 'Saved', description: 'The earlier wording is kept with it.' });
        setEditing(false);
      } else {
        const saved = await create.mutateAsync({ familyId, details, files });
        showToast({ variant: 'success', title: 'Saved to your log', description: 'Only you can see it.' });
        onCreated(saved);
      }
    } catch (failure) {
      fail(failure, 'That did not save. Nothing was lost: try again.');
    }
  };

  const attach = async (chosen: File[]) => {
    if (!concern || chosen.length === 0) return;
    setError(null);
    try {
      await addEvidence.mutateAsync({ familyId, id: concern.id, version: concern.version, files: chosen });
      showToast({ variant: 'success', title: chosen.length === 1 ? 'File added' : `${chosen.length} files added` });
    } catch (failure) {
      fail(failure, 'The files did not upload. Try again.');
    }
  };

  const discard = async () => {
    if (!concern) return;
    try {
      await remove.mutateAsync({ familyId, id: concern.id, version: concern.version });
      showToast({ variant: 'success', title: 'Removed from your log' });
      onClose();
    } catch (failure) {
      fail(failure, 'That did not work. Try again.');
    }
  };

  const errorCallout = error && (
    <div className="document-callout document-callout--rose" role="alert">
      <CircleAlert size={16} aria-hidden="true" />
      <span>{error}</span>
      {stale && (
        <button type="button" className="cp-button cp-button--secondary cp-button--sm contact-reload" onClick={() => void reload()}>
          <RotateCw size={14} aria-hidden="true" /> Reload
        </button>
      )}
    </div>
  );

  const toggleChild = (id: string) =>
    set('childIds', values.childIds.includes(id)
      ? values.childIds.filter((current) => current !== id)
      : children.filter((child) => child.id === id || values.childIds.includes(child.id)).map((child) => child.id));

  if (editing) {
    return (
      <DocumentSheet
        open={open}
        title={concern ? 'Correct this entry' : 'Record a concern'}
        description={concern ? 'Correct an entry in your private concerns log' : 'Write an entry in your private concerns log'}
        subtitle="Write what happened, not what you think of it. Facts hold up best."
        leading={<Lock size={18} aria-hidden="true" className="concern-lock" />}
        onClose={onClose}
        footer={(
          <>
            <button type="submit" form={FORM_ID} className="cp-button cp-button--primary" disabled={saving}>
              {saving ? 'Saving…' : concern ? 'Save correction' : 'Save to my log'}
            </button>
            <button type="button" className="cp-button cp-button--quiet" onClick={() => (concern ? setEditing(false) : onClose())}>
              Cancel
            </button>
          </>
        )}
      >
        <form id={FORM_ID} className="document-form concern-form" onSubmit={save} noValidate>
          <p className="document-callout document-callout--slate concern-private">
            <Lock size={16} aria-hidden="true" />
            <span>Only you can see this. It is never shared with your co-parent or family viewers.</span>
          </p>
          <div className="document-row2">
            <div className="document-field">
              <label htmlFor="concern-day">When did it happen?</label>
              <input
                id="concern-day"
                type="date"
                max={ymdToday(new Date())}
                value={values.occurredOn}
                onChange={(event) => set('occurredOn', event.target.value)}
              />
            </div>
            <div className="document-field">
              <label htmlFor="concern-time">Time (optional)</label>
              <input id="concern-time" type="time" value={values.occurredTime} onChange={(event) => set('occurredTime', event.target.value)} />
              {values.occurredTime && (
                <label className="concern-inline-check">
                  <input
                    type="checkbox"
                    checked={values.timeApproximate}
                    onChange={(event) => set('timeApproximate', event.target.checked)}
                  />
                  About this time
                </label>
              )}
            </div>
          </div>
          <p className="document-hint">The time you save it is recorded separately and can't be changed.</p>

          <fieldset className="document-field">
            <legend>Which children?</legend>
            <div className="document-choices">
              {children.map((child) => (
                <label key={child.id} className={`document-choice${values.childIds.includes(child.id) ? ' is-on' : ''}`}>
                  <input type="checkbox" checked={values.childIds.includes(child.id)} onChange={() => toggleChild(child.id)} />
                  {child.firstName}
                </label>
              ))}
            </div>
          </fieldset>

          <div className="document-row2">
            <div className="document-field">
              <label htmlFor="concern-custody">Who had them?</label>
              <select
                id="concern-custody"
                value={custodyValue}
                onChange={(event) => setValues((current) => ({
                  ...current,
                  custodyParentId: event.target.value,
                  custodyChosen: true,
                }))}
              >
                <option value="">Not sure / nobody</option>
                {parents.map((parent) => (
                  <option key={parent.id} value={parent.id}>{parent.name}</option>
                ))}
              </select>
              {!values.custodyChosen && suggested && (
                <p className="document-hint">From the custody calendar.</p>
              )}
            </div>
            <div className="document-field">
              <label htmlFor="concern-category">What kind of concern?</label>
              <select id="concern-category" value={values.category} onChange={(event) => set('category', event.target.value)}>
                <option value="">Choose…</option>
                {CONCERN_CATEGORIES.map((item) => (
                  <option key={item.key} value={item.key}>{item.label}</option>
                ))}
                <option value={OWN_CATEGORY}>Something else…</option>
              </select>
              {values.category === OWN_CATEGORY && (
                <input
                  aria-label="Your category"
                  className="concern-own-category"
                  value={values.ownCategory}
                  maxLength={CATEGORY_MAX}
                  placeholder="e.g. Diet"
                  onChange={(event) => set('ownCategory', event.target.value)}
                />
              )}
            </div>
          </div>

          <div className="document-field">
            <label htmlFor="concern-title">Summary</label>
            <input
              id="concern-title"
              value={values.title}
              maxLength={TITLE_MAX}
              placeholder="e.g. Left at home on her own"
              onChange={(event) => set('title', event.target.value)}
            />
          </div>
          <div className="document-field">
            <label htmlFor="concern-what">What happened</label>
            <textarea
              id="concern-what"
              rows={6}
              maxLength={WHAT_HAPPENED_MAX}
              value={values.whatHappened}
              placeholder="Who, where, what you saw or were told, in order."
              onChange={(event) => set('whatHappened', event.target.value)}
            />
          </div>
          <div className="document-field">
            <label htmlFor="concern-words">In their words (optional)</label>
            <textarea
              id="concern-words"
              rows={3}
              maxLength={CHILD_WORDS_MAX}
              value={values.childWords}
              onChange={(event) => set('childWords', event.target.value)}
            />
            <p className="document-hint">Write exactly what the child said, as close as you remember it.</p>
          </div>
          <fieldset className="document-field">
            <legend>How you found out</legend>
            <div className="document-choices">
              {(Object.keys(SOURCE_LABELS) as ConcernSource[]).map((source) => (
                <label key={source} className={`document-choice${values.source === source ? ' is-on' : ''}`}>
                  <input
                    type="radio"
                    name="concern-source"
                    checked={values.source === source}
                    onChange={() => set('source', source)}
                  />
                  {SOURCE_LABELS[source]}
                </label>
              ))}
            </div>
          </fieldset>
          <div className="document-field">
            <label htmlFor="concern-action">What you did (optional)</label>
            <textarea
              id="concern-action"
              rows={3}
              maxLength={ACTION_TAKEN_MAX}
              value={values.actionTaken}
              onChange={(event) => set('actionTaken', event.target.value)}
            />
          </div>

          {!concern && (
            <div className="document-field">
              <label htmlFor="concern-files">Evidence (optional)</label>
              <input
                id="concern-files"
                type="file"
                multiple
                accept={ACCEPT}
                onChange={(event) => setFiles(Array.from(event.target.files ?? []))}
              />
              <p className="document-hint">
                Photos, screenshots, PDFs, voice notes or short videos, up to 20 MB each. Each file is fingerprinted when
                it's saved, so you can show later that it hasn't changed.
              </p>
              {files.length > 0 && (
                <ul className="concern-pending">
                  {files.map((file) => <li key={`${file.name}-${file.size}`}>{file.name}</li>)}
                </ul>
              )}
            </div>
          )}
          {errorCallout}
        </form>
      </DocumentSheet>
    );
  }

  if (!concern) return null;
  const content = concern.content;
  const custodyName = nameOfParent(content.custodyParentId);
  const shownEvidence = concern.evidence.filter((file) => !file.removedAt);
  const removedCount = concern.evidence.length - shownEvidence.length;

  return (
    <DocumentSheet
      open={open}
      title={content.title}
      description="An entry in your private concerns log"
      leading={<ChildDots ids={content.childIds} children={children} />}
      subtitle={`Happened ${happenedText(content)}`}
      onClose={onClose}
      footer={(
        <>
          <button type="button" className="cp-button cp-button--secondary cp-button--sm" onClick={() => setEditing(true)}>
            <Pencil size={15} aria-hidden="true" /> Correct
          </button>
          <button
            type="button"
            className="cp-button cp-button--secondary cp-button--sm"
            onClick={() => fileInput.current?.click()}
            disabled={addEvidence.isPending}
          >
            <Paperclip size={15} aria-hidden="true" /> {addEvidence.isPending ? 'Uploading…' : 'Add evidence'}
          </button>
          {confirmingDelete ? (
            <>
              <button type="button" className="cp-button cp-button--danger-solid cp-button--sm" onClick={() => void discard()} disabled={remove.isPending}>
                Remove entry
              </button>
              <button type="button" className="cp-button cp-button--quiet cp-button--sm" onClick={() => setConfirmingDelete(false)}>
                Keep it
              </button>
            </>
          ) : (
            <button type="button" className="cp-button cp-button--quiet cp-button--sm" onClick={() => setConfirmingDelete(true)}>
              <Trash2 size={15} aria-hidden="true" /> Remove
            </button>
          )}
          <input
            ref={fileInput}
            type="file"
            multiple
            accept={ACCEPT}
            hidden
            data-testid="concern-add-files"
            onChange={(event) => {
              const chosen = Array.from(event.target.files ?? []);
              event.target.value = '';
              void attach(chosen);
            }}
          />
        </>
      )}
    >
      {errorCallout}
      <ConcernFacts content={content} children={children} custodyName={custodyName} recordedAt={concern.recordedAt} />
      <ConcernWords content={content} children={children} />

      <section className="concern-section" aria-labelledby="concern-evidence-title">
        <h3 id="concern-evidence-title" className="document-h3">
          Evidence {shownEvidence.length > 0 && <small>{shownEvidence.length}</small>}
        </h3>
        {shownEvidence.length === 0 ? (
          <p className="document-muted">No files yet.</p>
        ) : (
          <ul className="concern-evidence">
            {shownEvidence.map((file) => (
              <EvidenceItem
                key={file.id}
                familyId={familyId}
                concernId={concern.id}
                evidence={file}
                removing={removeEvidence.isPending}
                onRemove={() => void removeEvidence
                  .mutateAsync({ familyId, id: concern.id, version: concern.version, evidenceId: file.id })
                  .catch((failure: unknown) => fail(failure, 'That did not work. Try again.'))}
              />
            ))}
          </ul>
        )}
        {removedCount > 0 && (
          <p className="document-hint">{removedCount === 1 ? 'One file was' : `${removedCount} files were`} removed. Removed files are kept, not deleted.</p>
        )}
      </section>

      {(concern.revisions?.length ?? 0) > 0 && (
        <details className="concern-revisions">
          <summary>Earlier versions ({concern.revisions!.length})</summary>
          <ol>
            {[...concern.revisions!].reverse().map((revision) => (
              <li key={revision.replacedAt}>
                <p className="concern-revisions__when">Replaced {stampText(revision.replacedAt)}</p>
                <p className="concern-revisions__title">{revision.content.title}</p>
                <ConcernWords content={revision.content} children={children} compact />
              </li>
            ))}
          </ol>
        </details>
      )}
    </DocumentSheet>
  );
}

function ConcernFacts({
  content,
  children,
  custodyName,
  recordedAt,
}: {
  content: ConcernContent;
  children: DocChild[];
  custodyName: string | null;
  recordedAt: string;
}) {
  const category = categoryLabel(content.category);
  return (
    <dl className="document-facts concern-facts">
      <dt>Happened</dt>
      <dd>{happenedText(content)}</dd>
      <dt>Recorded</dt>
      <dd>{stampText(recordedAt)}</dd>
      <dt>About</dt>
      <dd>{childNames(content.childIds, children) || '—'}</dd>
      {custodyName && (
        <>
          <dt>With</dt>
          <dd>{custodyName}</dd>
        </>
      )}
      {category && (
        <>
          <dt>Kind</dt>
          <dd>{category}</dd>
        </>
      )}
      {content.source && (
        <>
          <dt>How I know</dt>
          <dd>{SOURCE_LABELS[content.source]}</dd>
        </>
      )}
    </dl>
  );
}

function ConcernWords({
  content,
  children,
  compact = false,
}: {
  content: ConcernContent;
  children: DocChild[];
  compact?: boolean;
}) {
  const names = childNames(content.childIds, children);
  return (
    <div className={`concern-words${compact ? ' concern-words--compact' : ''}`}>
      <h4>What happened</h4>
      <p>{content.whatHappened}</p>
      {content.childWords && (
        <>
          <h4>In {names ? `${names}'s` : 'their'} words</h4>
          <blockquote>{content.childWords}</blockquote>
        </>
      )}
      {content.actionTaken && (
        <>
          <h4>What I did</h4>
          <p>{content.actionTaken}</p>
        </>
      )}
    </div>
  );
}
