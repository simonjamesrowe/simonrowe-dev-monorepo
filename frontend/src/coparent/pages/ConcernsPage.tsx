import { Lock, Mic, NotebookPen, Paperclip, Plus, Printer } from 'lucide-react';
import { useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';

import { custodyParentOn } from '../components/calendar/custody';
import { ConcernDrawer, type CustodyParent } from '../components/concerns/ConcernDrawer';
import {
  categoriesInUse,
  childNames,
  happenedText,
  liveEvidence,
  matchesFilter,
  stampText,
  type ConcernFilter,
} from '../components/concerns/concernText';
import { briefingChildren } from '../components/dashboard/briefing';
import { ChildDots } from '../components/documents/ChildDot';
import type { DocChild } from '../components/documents/documentText';
import { firstName } from '../components/expenses/parentTone';
import { useChildren, useCurrentParentId, useEvents, useParentsWithInvited } from '../hooks/api';
import { useConcern, useConcerns } from '../hooks/api/useConcerns';
import { useActiveFamily } from '../hooks/useMembership';
import { printSection } from '../lib/print/printSection';
import { SOURCE_LABELS, categoryLabel, type Concern } from '../types/concerns';

/**
 * The parent's private concerns log. Everything on this page is the caller's own: the server
 * returns no one else's entries, and nothing here is shared or sent anywhere.
 */
const ConcernsPage = () => {
  const [params, setParams] = useSearchParams();
  const { familyId, isLoading: familiesLoading } = useActiveFamily();
  const meId = useCurrentParentId(familyId);
  const { data: parentRows = [] } = useParentsWithInvited(familyId);
  const { data: childRows = [] } = useChildren(familyId);
  const { data: events } = useEvents(familyId);
  const list = useConcerns(familyId);
  const concernId = params.get('concern');
  const detail = useConcern(familyId, concernId);
  const [filter, setFilter] = useState<ConcernFilter>('all');
  const [adding, setAdding] = useState(() => params.get('new') === '1');
  const chronology = useRef<HTMLDivElement>(null);

  const children: DocChild[] = useMemo(() => briefingChildren(childRows), [childRows]);
  const concerns = useMemo(() => list.data ?? [], [list.data]);
  const parents: CustodyParent[] = useMemo(
    () => parentRows.map((parent) => ({ id: parent.id, name: parent.id === meId ? `${firstName(parent, 'You')} (you)` : firstName(parent) })),
    [parentRows, meId],
  );
  const custodyOn = (ymd: string) => (events ? custodyParentOn(events, ymd) : null);
  const nameOfParent = (id: string | null) => parents.find((parent) => parent.id === id)?.name ?? null;

  const open: Concern | null = concernId
    ? (detail.data?.id === concernId ? detail.data : undefined) ?? concerns.find((entry) => entry.id === concernId) ?? null
    : null;

  const setConcern = (id: string | null) =>
    setParams(
      (existing) => {
        const next = new URLSearchParams(existing);
        next.delete('new');
        if (id) next.set('concern', id);
        else next.delete('concern');
        return next;
      },
      { replace: true },
    );

  const closeNew = () => {
    setAdding(false);
    setConcern(null);
  };

  if (familiesLoading || list.isLoading) {
    return <div className="concern-page document-muted">Loading your log…</div>;
  }
  if (!familyId) {
    return (
      <div className="concern-page">
        <h1 className="concern-page__title">Concerns</h1>
        <p className="document-muted">Set up your family first.</p>
      </div>
    );
  }

  const shown = concerns.filter((concern) => matchesFilter(concern, filter));
  const chips: { key: ConcernFilter; label: string; ids?: string[] }[] = [
    { key: 'all', label: 'All' },
    ...children.map((child) => ({ key: child.id, label: child.firstName, ids: [child.id] })),
    ...categoriesInUse(concerns).map((category) => ({ key: `cat:${category.key}`, label: category.label })),
  ];
  const me = parentRows.find((parent) => parent.id === meId);

  return (
    <div className="concern-page">
      <header className="concern-page__head">
        <div>
          <h1 className="concern-page__title">Concerns</h1>
          <p className="concern-page__sub">Your private record of things that worried you.</p>
        </div>
        <div className="concern-page__actions">
          {concerns.length > 0 && (
            <button type="button" className="cp-button cp-button--secondary" onClick={() => printSection(chronology.current)}>
              <Printer size={16} aria-hidden="true" /> Print or save as PDF
            </button>
          )}
          <button type="button" className="cp-button cp-button--primary" onClick={() => setAdding(true)}>
            <Plus size={16} aria-hidden="true" /> Record a concern
          </button>
        </div>
      </header>

      <p className="document-callout document-callout--slate concern-private">
        <Lock size={16} aria-hidden="true" />
        <span>Only you can see this page. Your co-parent and family viewers can't, and nothing here is sent to anyone.</span>
      </p>

      {list.isError && (
        <p className="document-callout document-callout--rose" role="alert">
          Your log could not be loaded. Reload the page to try again.
        </p>
      )}

      {concerns.length === 0 && !list.isError ? (
        <section className="concern-empty">
          <NotebookPen size={34} aria-hidden="true" />
          <h2>Nothing recorded yet</h2>
          <p>
            When something about the children worries you, write it down here the same day: when it happened, who had
            them, what happened and what was said. Add screenshots, photos or voice notes as evidence. Each entry keeps
            the time you saved it, and any correction keeps the earlier wording.
          </p>
          <button type="button" className="cp-button cp-button--primary" onClick={() => setAdding(true)}>
            <Plus size={16} aria-hidden="true" /> Record a concern
          </button>
        </section>
      ) : (
        <>
          <div className="document-chips concern-chips" role="group" aria-label="Show entries for">
            {chips.map((chip) => (
              <button
                key={chip.key}
                type="button"
                className={`document-chip${filter === chip.key ? ' is-on' : ''}`}
                aria-pressed={filter === chip.key}
                onClick={() => setFilter(chip.key)}
              >
                {chip.ids && <ChildDots ids={chip.ids} children={children} />}
                {chip.label}{' '}
                <span className="document-chip__count">{concerns.filter((concern) => matchesFilter(concern, chip.key)).length}</span>
              </button>
            ))}
          </div>

          <ol className="concern-list">
            {shown.map((concern) => {
              const files = liveEvidence(concern);
              const audio = files.some((file) => file.mimeType.startsWith('audio/'));
              const custody = nameOfParent(concern.content.custodyParentId);
              return (
                <li key={concern.id}>
                  <button type="button" className="concern-card" onClick={() => setConcern(concern.id)}>
                    <span className="concern-card__when">
                      {happenedText(concern.content)}
                      {categoryLabel(concern.content.category) && (
                        <span className="concern-card__kind">{categoryLabel(concern.content.category)}</span>
                      )}
                    </span>
                    <span className="concern-card__title">{concern.content.title}</span>
                    <span className="concern-card__text">{concern.content.whatHappened}</span>
                    <span className="concern-card__meta">
                      <ChildDots ids={concern.content.childIds} children={children} />
                      {childNames(concern.content.childIds, children)}
                      {custody && <span>· with {custody}</span>}
                      {files.length > 0 && (
                        <span>
                          · {audio ? <Mic size={13} aria-hidden="true" /> : <Paperclip size={13} aria-hidden="true" />} {files.length}
                        </span>
                      )}
                      <span>· recorded {stampText(concern.recordedAt)}</span>
                      {concern.revisionCount > 0 && <span>· corrected</span>}
                    </span>
                  </button>
                </li>
              );
            })}
          </ol>
          {shown.length === 0 && <p className="document-muted">Nothing matches.</p>}
        </>
      )}

      {/* The printed chronology: hidden on screen, oldest first, every word and file named. */}
      <div ref={chronology} className="concern-chronology" aria-hidden="true">
        <h2>Concerns log{children.length > 0 ? `: ${childNames(children.map((child) => child.id), children)}` : ''}</h2>
        <p>
          Kept by {me?.fullName ?? 'me'} in CoParent · printed {stampText(new Date().toISOString())} · {shown.length}{' '}
          {shown.length === 1 ? 'entry' : 'entries'}. "Recorded" is when an entry was first saved, set by the server; it
          can't be edited.
        </p>
        <table>
          <thead>
            <tr>
              <th>Happened</th>
              <th>Recorded</th>
              <th>Entry</th>
            </tr>
          </thead>
          <tbody>
            {[...shown].reverse().map((concern) => {
              const files = liveEvidence(concern);
              const custody = nameOfParent(concern.content.custodyParentId);
              return (
                <tr key={concern.id}>
                  <td>
                    {happenedText(concern.content)}
                    {custody && <div>With {custody}</div>}
                  </td>
                  <td>{stampText(concern.recordedAt)}</td>
                  <td>
                    <strong>{concern.content.title}</strong>
                    {' '}({[categoryLabel(concern.content.category), childNames(concern.content.childIds, children)].filter(Boolean).join('; ')})
                    <p>{concern.content.whatHappened}</p>
                    {concern.content.childWords && <p>Their words: “{concern.content.childWords}”</p>}
                    {concern.content.actionTaken && <p>What I did: {concern.content.actionTaken}</p>}
                    {concern.content.source && <p>How I know: {SOURCE_LABELS[concern.content.source]}</p>}
                    {concern.revisionCount > 0 && (
                      <p>Corrected {concern.revisionCount === 1 ? 'once' : `${concern.revisionCount} times`}, last on {stampText(concern.updatedAt)}; earlier wording is kept.</p>
                    )}
                    {files.length > 0 && (
                      <p>
                        Evidence:{' '}
                        {files.map((file) => `${file.fileName} (added ${stampText(file.uploadedAt)}, SHA-256 ${file.sha256})`).join('; ')}
                      </p>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>

      {(adding || open) && (
        <ConcernDrawer
          key={adding ? 'new' : open?.id}
          open
          familyId={familyId}
          concern={adding ? null : open}
          children={children}
          parents={parents}
          custodyOn={custodyOn}
          onClose={() => (adding ? closeNew() : setConcern(null))}
          onCreated={(saved) => {
            setAdding(false);
            setConcern(saved.id);
          }}
          onReload={async () => (await detail.refetch()).data}
        />
      )}
    </div>
  );
};

export default ConcernsPage;
