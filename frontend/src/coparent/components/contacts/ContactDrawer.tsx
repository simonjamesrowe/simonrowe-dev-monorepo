import {
  Archive,
  ArchiveRestore,
  Check,
  CircleAlert,
  Copy,
  Globe,
  Info,
  Mail,
  Pencil,
  Phone,
  Plus,
  RotateCw,
  X,
} from 'lucide-react';
import { useState, type FormEvent } from 'react';

import { useArchiveContact, useCreateContact, useUpdateContact } from '../../hooks/api/useContacts';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import type { Contact, ContactHistoryAction, ContactKind } from '../../types/contacts';
import { ChildDots } from '../documents/ChildDot';
import { statusOf } from '../documents/documentErrors';
import { DocumentSheet } from '../documents/DocumentSheet';
import { forText, formatInstant, type DocChild } from '../documents/documentText';
import { useToast } from '../ui/ToastProvider';

import {
  ADDRESS_MAX,
  KINDS,
  LABEL_MAX,
  MAX_METHODS,
  NAME_MAX,
  NOTE_MAX,
  ORGANISATION_MAX,
  ROLE_MAX,
  WEBSITE_MAX,
  contactProblem,
  contactRequest,
  formValues,
  isEmail,
  kindLabel,
  mailtoHref,
  roleLine,
  safeWebsite,
  telHref,
  websiteHost,
  type ContactFormValues,
  type MethodRow,
} from './contactText';
import { useCopy } from './useCopy';

const HISTORY: Record<ContactHistoryAction, string> = {
  CREATED: 'Added',
  EDITED: 'Edited',
  ARCHIVED: 'Archived',
  RESTORED: 'Restored',
};

const FORM_ID = 'contact-form';

export interface ContactDrawerProps {
  open: boolean;
  familyId: string;
  /** The contact to show, or null to add a new one. */
  contact: Contact | null;
  children: DocChild[];
  /** "you" or a first name for a parent id. */
  nameOf: (parentId: string | null | undefined) => string;
  onClose: () => void;
  /** After a new contact is saved, so the page can show it. */
  onCreated: (contact: Contact) => void;
  /** Fetches the newest copy of the contact after a 409, so an edit starts again from it. */
  onReload: () => Promise<Contact | undefined>;
  /** Shows the contact with no edit or archive actions, for a member who cannot change it. */
  readOnly?: boolean;
  /** False leaves out who changed what, for a member who may not read edit history. */
  showHistory?: boolean;
}

function MethodRows({
  kind,
  rows,
  onChange,
}: {
  kind: 'phone' | 'email';
  rows: MethodRow[];
  onChange: (rows: MethodRow[]) => void;
}) {
  const noun = kind === 'phone' ? 'Phone' : 'Email';
  const update = (index: number, change: Partial<MethodRow>) =>
    onChange(rows.map((entry, at) => (at === index ? { ...entry, ...change } : entry)));
  return (
    <fieldset className="document-field contact-methods">
      <legend>{kind === 'phone' ? 'Phone numbers' : 'Email addresses'}</legend>
      {rows.map((entry, index) => (
        // Index keys are safe: every input is controlled, so nothing is kept per row in the DOM.
        <div key={index} className="contact-method">
          <input
            className="contact-method__label"
            aria-label={`${noun} ${index + 1} label`}
            placeholder={kind === 'phone' ? 'Mobile' : 'Work'}
            maxLength={LABEL_MAX}
            value={entry.label}
            onChange={(event) => update(index, { label: event.target.value })}
          />
          <input
            className="contact-method__value"
            aria-label={kind === 'phone' ? `Phone ${index + 1} number` : `Email ${index + 1} address`}
            type={kind === 'phone' ? 'tel' : 'email'}
            inputMode={kind === 'phone' ? 'tel' : 'email'}
            placeholder={kind === 'phone' ? '07700 900123' : 'name@example.com'}
            maxLength={kind === 'phone' ? 30 : 254}
            value={entry.value}
            onChange={(event) => update(index, { value: event.target.value })}
          />
          <button
            type="button"
            className="cp-icon-button cp-icon-button--sm"
            aria-label={`Remove ${noun.toLowerCase()} ${index + 1}`}
            onClick={() => onChange(rows.filter((_, at) => at !== index))}
          >
            <X size={14} aria-hidden="true" />
          </button>
        </div>
      ))}
      {rows.length < MAX_METHODS && (
        <button
          type="button"
          className="document-link contact-methods__add"
          onClick={() => onChange([...rows, { label: '', value: '' }])}
        >
          <Plus size={14} aria-hidden="true" /> {rows.length ? `Add another ${kind === 'phone' ? 'number' : 'email'}` : `Add ${kind === 'phone' ? 'a number' : 'an email'}`}
        </button>
      )}
    </fieldset>
  );
}

/** A contact: what it says and what either parent can do with it, or the form to add or edit one. */
export function ContactDrawer({
  open,
  familyId,
  contact,
  children,
  nameOf,
  onClose,
  onCreated,
  onReload,
  readOnly = false,
  showHistory = true,
}: ContactDrawerProps) {
  const { showToast } = useToast();
  const { copiedKey, copy } = useCopy();
  const create = useCreateContact();
  const update = useUpdateContact();
  const archive = useArchiveContact();
  const [editing, setEditing] = useState(contact === null);
  // The copy an edit started from: its version is what the save sends, so a change made by the
  // other parent meanwhile is refused (409) rather than overwritten.
  const [base, setBase] = useState<Contact | null>(contact);
  const [values, setValues] = useState<ContactFormValues>(() => formValues(contact));
  const [error, setError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);

  const saving = create.isPending || update.isPending;
  const set = <K extends keyof ContactFormValues>(key: K, value: ContactFormValues[K]) =>
    setValues((current) => ({ ...current, [key]: value }));

  const startEditing = () => {
    if (!contact) return;
    setBase(contact);
    setValues(formValues(contact));
    setError(null);
    setStale(false);
    setEditing(true);
  };

  const reload = async () => {
    const latest = (await onReload()) ?? contact;
    if (!latest) return;
    setBase(latest);
    setValues(formValues(latest));
    setError(null);
    setStale(false);
    if (latest.archivedAt) setEditing(false);
  };

  const toggleChild = (id: string) =>
    set('childIds', values.childIds.includes(id)
      ? values.childIds.filter((current) => current !== id)
      : children.filter((child) => child.id === id || values.childIds.includes(child.id)).map((child) => child.id));

  const save = async (event: FormEvent) => {
    event.preventDefault();
    const problem = contactProblem(values);
    if (problem) {
      setError(problem);
      return;
    }
    setError(null);
    setStale(false);
    const details = contactRequest(values, children);
    try {
      if (base) {
        const saved = await update.mutateAsync({ familyId, id: base.id, version: base.version, details });
        showToast({ variant: 'success', title: 'Contact saved', description: saved.name });
        setBase(saved);
        setEditing(false);
      } else {
        const saved = await create.mutateAsync({ familyId, details });
        showToast({ variant: 'success', title: 'Contact added', description: `${saved.name} is in the address book.` });
        onCreated(saved);
      }
    } catch (failure) {
      setStale(statusOf(failure) === 409);
      setError(apiErrorMessage(failure, 'That did not save. Try again.'));
    }
  };

  const toggleArchive = async () => {
    if (!contact) return;
    setError(null);
    const restore = !!contact.archivedAt;
    try {
      await archive.mutateAsync({ familyId, id: contact.id, version: contact.version, restore });
      showToast({
        variant: 'success',
        title: restore ? 'Restored' : 'Archived',
        description: restore ? `${contact.name} is back in the address book.` : 'Either of you can restore it.',
      });
      onClose();
    } catch (failure) {
      setStale(statusOf(failure) === 409);
      setError(apiErrorMessage(failure, 'That did not work. Try again.'));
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

  if (editing) {
    return (
      <DocumentSheet
        open={open}
        title={base ? 'Edit contact' : 'Add a contact'}
        description={base ? 'Change a contact in the family address book' : 'Add a contact to the family address book'}
        subtitle={base ? base.name : 'Both of you can see and edit it.'}
        onClose={onClose}
        footer={(
          <>
            <button type="submit" form={FORM_ID} className="cp-button cp-button--primary" disabled={saving}>
              {saving ? 'Saving…' : base ? 'Save contact' : 'Add contact'}
            </button>
            <button
              type="button"
              className="cp-button cp-button--quiet"
              onClick={() => (base && contact ? setEditing(false) : onClose())}
            >
              Cancel
            </button>
          </>
        )}
      >
        <form id={FORM_ID} className="document-form" onSubmit={save} noValidate>
          <div className="document-row2">
            <div className="document-field">
              <label htmlFor="contact-kind">Kind</label>
              <select id="contact-kind" value={values.kind} onChange={(event) => set('kind', event.target.value as ContactKind)}>
                {KINDS.map((kind) => (
                  <option key={kind.key} value={kind.key}>{kind.label}</option>
                ))}
              </select>
            </div>
            <div className="document-field">
              <label htmlFor="contact-name">Name</label>
              <input id="contact-name" value={values.name} maxLength={NAME_MAX} placeholder="e.g. Coach Dave" onChange={(event) => set('name', event.target.value)} />
            </div>
          </div>
          <div className="document-row2">
            <div className="document-field">
              <label htmlFor="contact-organisation">Organisation (optional)</label>
              <input id="contact-organisation" value={values.organisation} maxLength={ORGANISATION_MAX} placeholder="e.g. Hilly Fields FC" onChange={(event) => set('organisation', event.target.value)} />
            </div>
            <div className="document-field">
              <label htmlFor="contact-role">Role (optional)</label>
              <input id="contact-role" value={values.role} maxLength={ROLE_MAX} placeholder="e.g. Under 9s coach" onChange={(event) => set('role', event.target.value)} />
            </div>
          </div>
          <fieldset className="document-field">
            <legend>For</legend>
            <div className="document-choices">
              {children.map((child) => (
                <label key={child.id} className={`document-choice${values.childIds.includes(child.id) ? ' is-on' : ''}`}>
                  <input type="checkbox" checked={values.childIds.includes(child.id)} onChange={() => toggleChild(child.id)} />
                  {child.firstName}
                </label>
              ))}
              <label className={`document-choice${values.childIds.length === 0 ? ' is-on' : ''}`}>
                <input type="checkbox" checked={values.childIds.length === 0} onChange={() => set('childIds', [])} />
                Whole family
              </label>
            </div>
            <p className="document-hint">With no child ticked, it's for the whole family and shows under every child.</p>
          </fieldset>

          <MethodRows kind="phone" rows={values.phones} onChange={(rows) => set('phones', rows)} />
          <MethodRows kind="email" rows={values.emails} onChange={(rows) => set('emails', rows)} />

          <div className="document-field">
            <label htmlFor="contact-address">Address (optional)</label>
            <textarea id="contact-address" rows={3} maxLength={ADDRESS_MAX} value={values.address} onChange={(event) => set('address', event.target.value)} />
          </div>
          <div className="document-field">
            <label htmlFor="contact-website">Website (optional)</label>
            <input id="contact-website" type="url" inputMode="url" maxLength={WEBSITE_MAX} value={values.website} placeholder="e.g. hillyfieldsfc.co.uk" onChange={(event) => set('website', event.target.value)} />
          </div>
          <div className="document-field">
            <label htmlFor="contact-note">Note (optional)</label>
            <textarea id="contact-note" rows={2} maxLength={NOTE_MAX} value={values.note} placeholder="e.g. best to text, not call" onChange={(event) => set('note', event.target.value)} />
          </div>
          {errorCallout}
        </form>
      </DocumentSheet>
    );
  }

  if (!contact) return null;
  const role = roleLine(contact);
  const website = safeWebsite(contact.website);
  const history = contact.history;
  const copyButton = (key: string, text: string, what: string) => (
    <button
      type="button"
      className={`contact-action${copiedKey === key ? ' is-copied' : ''}`}
      aria-label={copiedKey === key ? 'Copied' : `Copy ${what}`}
      onClick={() => void copy(key, text)}
    >
      {copiedKey === key ? <Check size={14} aria-hidden="true" /> : <Copy size={14} aria-hidden="true" />}
      {copiedKey === key ? 'Copied' : 'Copy'}
    </button>
  );

  return (
    <DocumentSheet
      open={open}
      title={contact.name}
      description="A contact in the family address book"
      leading={<ChildDots ids={contact.childIds} children={children} />}
      subtitle={[kindLabel(contact.kind), role].filter(Boolean).join(' · ')}
      onClose={onClose}
      footer={readOnly ? undefined : (
        <>
          {!contact.archivedAt && (
            <button type="button" className="cp-button cp-button--secondary cp-button--sm" onClick={startEditing}>
              <Pencil size={15} aria-hidden="true" /> Edit
            </button>
          )}
          {contact.archivedAt ? (
            <button type="button" className="cp-button cp-button--secondary cp-button--sm" onClick={() => void toggleArchive()} disabled={archive.isPending}>
              <ArchiveRestore size={15} aria-hidden="true" /> Restore
            </button>
          ) : (
            <button type="button" className="cp-button cp-button--quiet cp-button--sm" onClick={() => void toggleArchive()} disabled={archive.isPending}>
              <Archive size={15} aria-hidden="true" /> Archive
            </button>
          )}
        </>
      )}
    >
      {errorCallout}
      {contact.archivedAt && (
        <p className="document-callout document-callout--slate">
          <Info size={16} aria-hidden="true" />
          <span>
            Archived by {nameOf(contact.archivedBy)} on {formatInstant(contact.archivedAt)}. It's hidden from the
            address book, not deleted. Restore it to edit it.
          </span>
        </p>
      )}

      {(contact.phones.length > 0 || contact.emails.length > 0) && (
        <ul className="contact-reach" aria-label="Ways to reach them">
          {contact.phones.map((phone, index) => (
            <li key={`phone-${index}`} className="contact-reach__item">
              <Phone size={16} aria-hidden="true" />
              <span className="contact-reach__text">
                <span className="contact-reach__value">{phone.value}</span>
                {phone.label && <span className="contact-reach__label">{phone.label}</span>}
              </span>
              <a className="contact-action" href={telHref(phone.value)} aria-label={`Call ${phone.value}`}>Call</a>
              {copyButton(`phone-${index}`, phone.value, phone.value)}
            </li>
          ))}
          {contact.emails.map((email, index) => (
            <li key={`email-${index}`} className="contact-reach__item">
              <Mail size={16} aria-hidden="true" />
              <span className="contact-reach__text">
                <span className="contact-reach__value">{email.value}</span>
                {email.label && <span className="contact-reach__label">{email.label}</span>}
              </span>
              {isEmail(email.value) && (
                <a className="contact-action" href={mailtoHref(email.value)} aria-label={`Email ${email.value}`}>Email</a>
              )}
              {copyButton(`email-${index}`, email.value, email.value)}
            </li>
          ))}
        </ul>
      )}

      <dl className="document-facts">
        <dt>For</dt>
        <dd>{forText(contact.childIds, children)}</dd>
        <dt>Kind</dt>
        <dd>{kindLabel(contact.kind)}</dd>
        {contact.role && (
          <>
            <dt>Role</dt>
            <dd>{contact.role}</dd>
          </>
        )}
        {contact.organisation && (
          <>
            <dt>Organisation</dt>
            <dd>{contact.organisation}</dd>
          </>
        )}
        {contact.address && (
          <>
            <dt>Address</dt>
            <dd className="document-facts__note">
              {contact.address}
              <span className="contact-facts__action">{copyButton('address', contact.address, 'address')}</span>
            </dd>
          </>
        )}
        {contact.website && (
          <>
            <dt>Website</dt>
            <dd>
              {website ? (
                <a className="contact-link" href={website} target="_blank" rel="noopener noreferrer">
                  <Globe size={14} aria-hidden="true" /> {websiteHost(website)}
                </a>
              ) : (
                contact.website
              )}
            </dd>
          </>
        )}
        {contact.note && (
          <>
            <dt>Note</dt>
            <dd className="document-facts__note">{contact.note}</dd>
          </>
        )}
      </dl>

      {showHistory && (
        <section>
          <h3 className="document-h3">History</h3>
          {history ? (
            <ul className="document-log">
              {history.map((item, index) => (
                <li key={`${item.action}-${item.at}-${index}`}>
                  <span>
                    {HISTORY[item.action] ?? item.action}
                    {item.parentId ? ` by ${nameOf(item.parentId)}` : ''}
                  </span>
                  <time dateTime={item.at}>{formatInstant(item.at)}</time>
                </li>
              ))}
            </ul>
          ) : (
            <p className="document-muted">Loading history…</p>
          )}
        </section>
      )}
    </DocumentSheet>
  );
}
