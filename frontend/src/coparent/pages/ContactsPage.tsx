import {
  Baby,
  BookOpen,
  BookUser,
  GraduationCap,
  Heart,
  Info,
  Plus,
  Search,
  Star,
  Stethoscope,
  Trophy,
} from 'lucide-react';
import { useMemo, useState, type ReactNode } from 'react';
import { useSearchParams } from 'react-router-dom';

import { ContactCard } from '../components/contacts/ContactCard';
import { ContactDrawer } from '../components/contacts/ContactDrawer';
import {
  KINDS,
  groupByKind,
  matchesChild,
  matchesSearch,
  type ContactChildFilter,
} from '../components/contacts/contactText';
import { useCopy } from '../components/contacts/useCopy';
import { briefingChildren } from '../components/dashboard/briefing';
import { ChildDots } from '../components/documents/ChildDot';
import type { DocChild } from '../components/documents/documentText';
import { firstName } from '../components/expenses/parentTone';
import { useChildren, useCurrentParentId, useParentsWithInvited } from '../hooks/api';
import { useContact, useContacts } from '../hooks/api/useContacts';
import { useActiveFamily } from '../hooks/useMembership';
import type { Contact, ContactKind } from '../types/contacts';

const KIND_ICONS: Record<ContactKind, ReactNode> = {
  SCHOOL: <GraduationCap size={16} aria-hidden="true" />,
  HEALTH: <Stethoscope size={16} aria-hidden="true" />,
  ACTIVITY: <Trophy size={16} aria-hidden="true" />,
  CHILDCARE: <Baby size={16} aria-hidden="true" />,
  TUTORING: <BookOpen size={16} aria-hidden="true" />,
  FAMILY: <Heart size={16} aria-hidden="true" />,
  OTHER: <Star size={16} aria-hidden="true" />,
};

const INTRO = "The children's people and places, one tap from a call.";

const ContactsPage = () => {
  const [params, setParams] = useSearchParams();
  const { copiedKey, copy } = useCopy();
  const { familyId, isLoading: familiesLoading, can } = useActiveFamily();
  // A family viewer reads the address book: no adding, editing, archive or edit history.
  const canEdit = can('CONTACTS_EDIT');
  const canSeeArchive = can('ARCHIVE_READ');
  const meId = useCurrentParentId(familyId);
  // With the invited co-parent: contacts can be added before they join, and history names them.
  const { data: parents = [] } = useParentsWithInvited(familyId);
  const { data: childRows = [] } = useChildren(familyId);
  const current = useContacts(familyId);
  const archived = useContacts(canSeeArchive ? familyId : undefined, true);
  const contactId = params.get('contact');
  const detail = useContact(familyId, contactId);

  const [childFilter, setChildFilter] = useState<ContactChildFilter>('all');
  const [showArchived, setShowArchived] = useState(false);
  const [query, setQuery] = useState('');
  const [adding, setAdding] = useState(false);

  const children: DocChild[] = useMemo(() => briefingChildren(childRows), [childRows]);
  const contacts = useMemo(() => current.data ?? [], [current.data]);
  const archivedContacts = useMemo(() => archived.data ?? [], [archived.data]);

  const nameOf = (parentId: string | null | undefined) =>
    parentId && parentId === meId ? 'you' : firstName(parents.find((parent) => parent.id === parentId), 'your co-parent');

  // The detail carries the history; until it loads, the listed copy is shown at once.
  const open: Contact | null = contactId
    ? (detail.data?.id === contactId ? detail.data : undefined)
      ?? contacts.find((entry) => entry.id === contactId)
      ?? archivedContacts.find((entry) => entry.id === contactId)
      ?? null
    : null;

  const setContact = (id: string | null) =>
    setParams(
      (existing) => {
        const next = new URLSearchParams(existing);
        if (id) next.set('contact', id);
        else next.delete('contact');
        return next;
      },
      { replace: true },
    );

  if (familiesLoading || current.isLoading) {
    return <div className="contact-page document-muted">Loading contacts…</div>;
  }
  if (!familyId) {
    return (
      <div className="contact-page">
        <h1 className="contact-page__title">Contacts</h1>
        <p className="document-muted">Set up your family to start keeping contacts.</p>
      </div>
    );
  }

  const firstVisit = !current.isError && contacts.length === 0 && archivedContacts.length === 0 && !archived.isLoading;
  const pool = showArchived ? archivedContacts : contacts;
  const shown = pool
    .filter((contact) => matchesChild(contact, childFilter))
    .filter((contact) => matchesSearch(contact, query));
  const groups = groupByKind(shown);
  const chips: { key: ContactChildFilter; label: string; ids?: string[] }[] = [
    { key: 'all', label: 'All' },
    ...children.map((child) => ({ key: child.id, label: child.firstName, ids: [child.id] })),
  ];
  const countFor = (key: ContactChildFilter) => contacts.filter((contact) => matchesChild(contact, key)).length;
  const addButton = (className: string) => (
    <button type="button" className={`cp-button cp-button--primary ${className}`} onClick={() => setAdding(true)}>
      <Plus size={16} aria-hidden="true" /> Add contact
    </button>
  );

  return (
    <div className="contact-page">
      <header className="contact-page__head">
        <div>
          <h1 className="contact-page__title">Contacts</h1>
          <p className="contact-page__sub">{INTRO}</p>
        </div>
        {!firstVisit && canEdit && <div className="contact-page__actions">{addButton('contact-page__add')}</div>}
      </header>

      {current.isError && (
        <p className="document-callout document-callout--rose contact-page__callout" role="alert">
          The contacts could not be loaded. Reload the page to try again.
        </p>
      )}

      {firstVisit ? (
        <section className="contact-empty">
          <BookUser size={34} aria-hidden="true" />
          <h2>No contacts yet</h2>
          {canEdit ? (
            <p>
              Keep the school office, the GP, coaches, childminders and grandparents here. You both see every
              contact and either of you can add or change one.
            </p>
          ) : (
            <p>The parents have not added any contacts yet.</p>
          )}
          {canEdit && addButton('')}
          <ul className="contact-starter">
            {KINDS.map((kind) => (
              <li key={kind.key}>
                {KIND_ICONS[kind.key]} {kind.label}
              </li>
            ))}
          </ul>
        </section>
      ) : (
        <>
          <div className="document-bar">
            <label className="document-search">
              <Search size={16} aria-hidden="true" />
              <input
                type="search"
                aria-label="Search contacts"
                placeholder="Search names, roles, numbers or emails"
                value={query}
                onChange={(event) => setQuery(event.target.value)}
              />
            </label>
            <div className="document-chips" role="group" aria-label="Show contacts for">
              {chips.map((chip) => (
                <button
                  key={chip.key}
                  type="button"
                  className={`document-chip${childFilter === chip.key ? ' is-on' : ''}`}
                  aria-pressed={childFilter === chip.key}
                  onClick={() => setChildFilter(chip.key)}
                >
                  {chip.ids && <ChildDots ids={chip.ids} children={children} />}
                  {chip.label} <span className="document-chip__count">{countFor(chip.key)}</span>
                </button>
              ))}
              {canSeeArchive && (
                <button
                  type="button"
                  className={`document-chip${showArchived ? ' is-on' : ''}`}
                  aria-pressed={showArchived}
                  onClick={() => setShowArchived(!showArchived)}
                >
                  Archived <span className="document-chip__count">{archivedContacts.length}</span>
                </button>
              )}
            </div>
          </div>

          {showArchived && (
            <p className="document-callout document-callout--slate contact-page__callout">
              <Info size={16} aria-hidden="true" />
              <span>Archived contacts are hidden from the address book but never deleted. Either of you can restore one.</span>
            </p>
          )}

          {groups.map(({ kind, contacts: inKind }) => (
            <section key={kind.key} className="contact-section" aria-labelledby={`contact-section-${kind.key}`}>
              <h2 id={`contact-section-${kind.key}`} className="contact-section__title">
                {KIND_ICONS[kind.key]} {kind.label} <small>{inKind.length}</small>
              </h2>
              <div className="contact-grid">
                {inKind.map((contact) => (
                  <ContactCard
                    key={contact.id}
                    contact={contact}
                    children={children}
                    copiedKey={copiedKey}
                    onCopy={(key, text) => void copy(key, text)}
                    onOpen={() => setContact(contact.id)}
                  />
                ))}
              </div>
            </section>
          ))}
          {shown.length === 0 && (
            <div className="contact-empty-note">
              <p>{showArchived && pool.length === 0 ? 'Nothing is archived.' : 'Nothing matches.'}</p>
              {query.trim() && (
                <button type="button" className="document-link" onClick={() => setQuery('')}>
                  Clear the search
                </button>
              )}
            </div>
          )}

          {canEdit && (
            <button type="button" className="contact-fab" aria-label="Add contact" onClick={() => setAdding(true)}>
              <Plus size={24} aria-hidden="true" />
            </button>
          )}
        </>
      )}

      {((adding && canEdit) || open) && (
        <ContactDrawer
          // A new key per contact (or for a new one) starts the drawer afresh, out of any edit.
          key={adding ? 'new' : open?.id}
          open
          familyId={familyId}
          contact={adding ? null : open}
          children={children}
          nameOf={nameOf}
          readOnly={!canEdit}
          showHistory={can('HISTORY_READ')}
          onClose={() => (adding ? setAdding(false) : setContact(null))}
          onCreated={(saved) => {
            setAdding(false);
            setContact(saved.id);
          }}
          onReload={async () => (await detail.refetch()).data}
        />
      )}
    </div>
  );
};

export default ContactsPage;
