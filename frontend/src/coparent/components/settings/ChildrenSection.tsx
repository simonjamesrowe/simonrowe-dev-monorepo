import { Link2, Pencil, Plus, TriangleAlert } from 'lucide-react';
import { useEffect, useState } from 'react';

import type { Child } from '../../lib/api/client';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import { CloseButton } from '../ui/CloseButton';

/** The school's year groups, as Term Time names them. */
const YEAR_GROUPS = ['Reception', 'Year 1', 'Year 2', 'Year 3', 'Year 4', 'Year 5', 'Year 6'];

export type ChildDraft = {
  fullName: string;
  dateOfBirth: string;
  school?: string;
  medicalNotes?: string;
};

export type SchoolCalendarDraft = { classTeacher: string; yearGroup: string };

interface ChildrenSectionProps {
  /** The active family's children. */
  children: Child[];
  /** Opens the editor on this child, for links from elsewhere (`?childId=`). */
  childIdToEdit?: string;
  onCloseChildEditor?: () => void;
  onAddChild?: (child: ChildDraft) => Promise<unknown> | void;
  onUpdateChild?: (id: string, updates: Partial<ChildDraft>) => Promise<unknown> | void;
  /** Links a child to Term Time's school calendar, or unlinks them with null. */
  onSaveSchoolCalendar?: (id: string, link: SchoolCalendarDraft | null) => Promise<unknown> | void;
}

function calculateAge(dateOfBirth: string): number {
  const today = new Date();
  const birthDate = new Date(dateOfBirth);
  let age = today.getFullYear() - birthDate.getFullYear();
  const monthDiff = today.getMonth() - birthDate.getMonth();
  if (monthDiff < 0 || (monthDiff === 0 && today.getDate() < birthDate.getDate())) {
    age--;
  }
  return age;
}

/** "9 · Year 4, Harriet's class · Hillside Primary" */
function childSummary(child: Child): string {
  const link = child.schoolCalendar;
  const year = link?.currentYearGroup
    ? link.classTeacher
      ? `${link.currentYearGroup}, ${link.classTeacher}'s class`
      : link.currentYearGroup
    : null;
  return [String(calculateAge(child.dateOfBirth)), year, child.school].filter(Boolean).join(' · ');
}

/**
 * The family's children: a row each with an Edit button, an add form, and the editor (name, date
 * of birth, school, medical notes and the school calendar link).
 */
export function ChildrenSection({
  children,
  childIdToEdit,
  onCloseChildEditor,
  onAddChild,
  onUpdateChild,
  onSaveSchoolCalendar,
}: ChildrenSectionProps) {
  const [adding, setAdding] = useState(false);
  const [childName, setChildName] = useState('');
  const [childDob, setChildDob] = useState('');
  const [childSchool, setChildSchool] = useState('');
  const [childMedicalNotes, setChildMedicalNotes] = useState('');
  const [addError, setAddError] = useState<string | null>(null);
  const [savingAdd, setSavingAdd] = useState(false);
  const [editingChildId, setEditingChildId] = useState<string | null>(null);
  const [editChildName, setEditChildName] = useState('');
  const [editChildDob, setEditChildDob] = useState('');
  const [editChildSchool, setEditChildSchool] = useState('');
  const [editChildMedicalNotes, setEditChildMedicalNotes] = useState('');
  const [editSchoolLinked, setEditSchoolLinked] = useState(false);
  const [editClassTeacher, setEditClassTeacher] = useState('');
  const [editYearGroup, setEditYearGroup] = useState('');
  const [editError, setEditError] = useState<string | null>(null);
  const [savingEdit, setSavingEdit] = useState(false);

  const editingChild =
    (editingChildId ? children.find((c) => c.id === editingChildId) : undefined) ??
    (childIdToEdit ? children.find((c) => c.id === childIdToEdit) : undefined);
  // With no children the form is the only thing worth showing, so it is open from the start.
  const showAddForm = Boolean(onAddChild) && (adding || children.length === 0);

  useEffect(() => {
    if (!editingChild) return;
    setEditChildName(editingChild.fullName);
    setEditChildDob(editingChild.dateOfBirth);
    setEditChildSchool(editingChild.school ?? '');
    setEditChildMedicalNotes(editingChild.medicalNotes ?? '');
    setEditSchoolLinked(Boolean(editingChild.schoolCalendar));
    setEditClassTeacher(editingChild.schoolCalendar?.classTeacher ?? '');
    setEditYearGroup(editingChild.schoolCalendar?.yearGroup ?? '');
    setEditError(null);
    // Keyed on the child's values, not the object: React Query hands back a new object on every
    // background refetch (window focus, say), and resetting the fields then would throw away
    // what the parent is typing.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [
    editingChild?.dateOfBirth,
    editingChild?.fullName,
    editingChild?.id,
    editingChild?.medicalNotes,
    editingChild?.school,
    editingChild?.schoolCalendar,
  ]);

  const closeEditor = () => {
    setEditingChildId(null);
    setEditError(null);
    onCloseChildEditor?.();
  };

  const handleSaveChild = async () => {
    if (!editingChild) return;
    const trimmedName = editChildName.trim();
    if (!trimmedName || !editChildDob) return;
    setSavingEdit(true);
    setEditError(null);
    // Two requests: the details, then the school calendar link. When only the second fails the
    // error must say the details were kept, or it reads as though nothing was saved.
    let detailsSaved = false;
    try {
      await onUpdateChild?.(editingChild.id, {
        fullName: trimmedName,
        dateOfBirth: editChildDob,
        // An emptied field is sent as '' on purpose: an omitted field means "leave unchanged",
        // so sending undefined made it impossible to clear a school or medical note.
        school: editChildSchool.trim(),
        medicalNotes: editChildMedicalNotes.trim(),
      });
      detailsSaved = true;

      const link = editingChild.schoolCalendar;
      if (!editSchoolLinked) {
        if (link) await onSaveSchoolCalendar?.(editingChild.id, null);
      } else {
        // Saved again when unchanged but entered for an earlier school year: saving is how a
        // parent confirms the class for this year.
        const changed =
          !link ||
          !link.classIsCurrent ||
          (link.classTeacher ?? '') !== editClassTeacher.trim() ||
          (link.yearGroup ?? '') !== editYearGroup;
        if (changed) {
          await onSaveSchoolCalendar?.(editingChild.id, {
            classTeacher: editClassTeacher.trim(),
            yearGroup: editYearGroup,
          });
        }
      }
      closeEditor();
    } catch (failure) {
      setEditError(
        detailsSaved
          ? `${editingChild.fullName}'s details were saved, but not the school calendar link. ${apiErrorMessage(
              failure,
              'Try saving again.',
            )}`
          : apiErrorMessage(failure, 'The changes could not be saved. Try again.'),
      );
    } finally {
      setSavingEdit(false);
    }
  };

  const handleAddChild = async (event: React.FormEvent) => {
    event.preventDefault();
    const trimmedName = childName.trim();
    if (!trimmedName || !childDob) return;
    setSavingAdd(true);
    setAddError(null);
    try {
      await onAddChild?.({
        fullName: trimmedName,
        dateOfBirth: childDob,
        school: childSchool || undefined,
        medicalNotes: childMedicalNotes || undefined,
      });
      setChildName('');
      setChildDob('');
      setChildSchool('');
      setChildMedicalNotes('');
      setAdding(false);
    } catch (failure) {
      setAddError(apiErrorMessage(failure, 'The child could not be added. Try again.'));
    } finally {
      setSavingAdd(false);
    }
  };

  return (
    <>
      {editingChild && (
        <div className="fixed inset-0 z-50">
          <button
            type="button"
            aria-label="Close child editor"
            className="absolute inset-0 bg-slate-950/30 backdrop-blur-sm"
            onClick={closeEditor}
          />
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="child-editor-title"
            className="absolute inset-x-0 bottom-0 mx-auto w-full max-w-2xl rounded-t-3xl border border-slate-200 bg-white p-6 shadow-2xl sm:inset-y-0 sm:my-auto sm:rounded-3xl dark:border-slate-700 dark:bg-slate-900"
          >
            <div className="flex items-start justify-between gap-4">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wide text-slate-400 dark:text-slate-500">
                  Edit child
                </p>
                <h3
                  id="child-editor-title"
                  className="mt-1 text-lg font-bold text-slate-900 dark:text-white"
                >
                  {editingChild.fullName}
                </h3>
              </div>
              <CloseButton onClick={closeEditor} />
            </div>

            <div className="mt-6 grid gap-4 sm:grid-cols-2">
              <div className="sm:col-span-2">
                <label
                  htmlFor="child-edit-full-name"
                  className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-400"
                >
                  Full name
                </label>
                <input
                  id="child-edit-full-name"
                  type="text"
                  value={editChildName}
                  onChange={(e) => setEditChildName(e.target.value)}
                  className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-teal-500 focus:outline-none focus:ring-2 focus:ring-teal-500/40 dark:border-slate-700 dark:bg-slate-900 dark:text-white"
                />
              </div>
              <div>
                <label
                  htmlFor="child-edit-date-of-birth"
                  className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-400"
                >
                  Date of birth
                </label>
                <input
                  id="child-edit-date-of-birth"
                  type="date"
                  value={editChildDob}
                  onChange={(e) => setEditChildDob(e.target.value)}
                  className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-teal-500 focus:outline-none focus:ring-2 focus:ring-teal-500/40 dark:border-slate-700 dark:bg-slate-900 dark:text-white"
                />
              </div>
              <div>
                <label
                  htmlFor="child-edit-school"
                  className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-400"
                >
                  School (optional)
                </label>
                <input
                  id="child-edit-school"
                  type="text"
                  value={editChildSchool}
                  onChange={(e) => setEditChildSchool(e.target.value)}
                  className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-teal-500 focus:outline-none focus:ring-2 focus:ring-teal-500/40 dark:border-slate-700 dark:bg-slate-900 dark:text-white"
                />
              </div>
              <fieldset className="school-link sm:col-span-2">
                <legend className="school-link__legend">School calendar</legend>
                <label className="school-link__toggle" htmlFor="child-edit-school-linked">
                  <input
                    id="child-edit-school-linked"
                    type="checkbox"
                    checked={editSchoolLinked}
                    onChange={(e) => setEditSchoolLinked(e.target.checked)}
                  />
                  Suggest events from Term Time&apos;s school calendar
                </label>
                {editSchoolLinked && (
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div>
                      <label
                        htmlFor="child-edit-class"
                        className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-400"
                      >
                        Class (teacher&apos;s first name)
                      </label>
                      <input
                        id="child-edit-class"
                        type="text"
                        value={editClassTeacher}
                        maxLength={40}
                        onChange={(e) => setEditClassTeacher(e.target.value)}
                        className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-teal-500 focus:outline-none focus:ring-2 focus:ring-teal-500/40 dark:border-slate-700 dark:bg-slate-900 dark:text-white"
                      />
                    </div>
                    <div>
                      <label
                        htmlFor="child-edit-year-group"
                        className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-400"
                      >
                        Year group
                      </label>
                      <select
                        id="child-edit-year-group"
                        value={editYearGroup}
                        onChange={(e) => setEditYearGroup(e.target.value)}
                        className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 focus:border-teal-500 focus:outline-none focus:ring-2 focus:ring-teal-500/40 dark:border-slate-700 dark:bg-slate-900 dark:text-white"
                      >
                        <option value="">
                          {editingChild.schoolCalendar?.currentYearGroup &&
                          !editingChild.schoolCalendar.yearGroup
                            ? `From date of birth (${editingChild.schoolCalendar.currentYearGroup})`
                            : 'From date of birth'}
                        </option>
                        {YEAR_GROUPS.map((year) => (
                          <option key={year} value={year}>
                            {year}
                          </option>
                        ))}
                      </select>
                    </div>
                  </div>
                )}
                {editSchoolLinked &&
                  editingChild.schoolCalendar?.classTeacher &&
                  !editingChild.schoolCalendar.classIsCurrent && (
                    <p className="school-link__note school-link__note--warn">
                      This class was entered for {editingChild.schoolCalendar.academicYear}. Check
                      it is still right for this school year, then save.
                    </p>
                  )}
                {editSchoolLinked && (
                  <p className="school-link__note">
                    Only events for this class or year group, and whole-school ones, are suggested.
                    Either parent approves each one before it goes on the calendar.
                  </p>
                )}
              </fieldset>
              <div className="sm:col-span-2">
                <label
                  htmlFor="child-edit-medical-notes"
                  className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-400"
                >
                  Medical notes (optional)
                </label>
                <textarea
                  id="child-edit-medical-notes"
                  value={editChildMedicalNotes}
                  onChange={(e) => setEditChildMedicalNotes(e.target.value)}
                  rows={3}
                  className="w-full resize-none rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-900 placeholder:text-slate-400 focus:border-teal-500 focus:outline-none focus:ring-2 focus:ring-teal-500/40 dark:border-slate-700 dark:bg-slate-900 dark:text-white"
                />
              </div>
            </div>

            {editError && (
              <p className="cp-settings__error mt-4" role="alert">
                {editError}
              </p>
            )}
            <div className="mt-6 flex flex-col gap-3 sm:flex-row sm:justify-end">
              <button type="button" onClick={closeEditor} className="cp-button cp-button--secondary">
                Cancel
              </button>
              <button
                type="button"
                onClick={() => void handleSaveChild()}
                disabled={!editChildName.trim() || !editChildDob || savingEdit}
                className="cp-button cp-button--primary"
              >
                {savingEdit ? 'Saving…' : 'Save changes'}
              </button>
            </div>
          </div>
        </div>
      )}


      <div className="cp-settings__pane-head">
        <div>
          <h2 className="cp-settings__title">Children</h2>
          <p className="cp-settings__intro">
            Who the family is organised around. Ages and year groups update themselves.
          </p>
        </div>
        {onAddChild && children.length > 0 && !adding && (
          <button type="button" className="cp-button cp-button--primary" onClick={() => setAdding(true)}>
            <Plus size={16} aria-hidden="true" />
            Add a child
          </button>
        )}
      </div>

      {showAddForm && (
        <section className="cp-settings__card" aria-labelledby="add-child-title">
          <header className="cp-settings__card-head">
            <h3 id="add-child-title" className="cp-settings__card-title">
              Add a child
            </h3>
          </header>
          <form className="cp-settings__form" aria-label="Add a child" onSubmit={(event) => void handleAddChild(event)}>
            <div className="cp-settings__grid">
              <div className="document-field cp-settings__grid-wide">
                <label htmlFor="new-child-name">Full name</label>
                <input
                  id="new-child-name"
                  type="text"
                  value={childName}
                  onChange={(e) => setChildName(e.target.value)}
                  placeholder="First and last name"
                />
              </div>
              <div className="document-field">
                <label htmlFor="new-child-dob">Date of birth</label>
                <input id="new-child-dob" type="date" value={childDob} onChange={(e) => setChildDob(e.target.value)} />
              </div>
              <div className="document-field">
                <label htmlFor="new-child-school">School (optional)</label>
                <input
                  id="new-child-school"
                  type="text"
                  value={childSchool}
                  onChange={(e) => setChildSchool(e.target.value)}
                  placeholder="School name"
                />
              </div>
              <div className="document-field cp-settings__grid-wide">
                <label htmlFor="new-child-medical-notes">Medical notes (optional)</label>
                <textarea
                  id="new-child-medical-notes"
                  value={childMedicalNotes}
                  onChange={(e) => setChildMedicalNotes(e.target.value)}
                  placeholder="Allergies, medications, or notes"
                  rows={2}
                />
              </div>
            </div>
            {addError && (
              <p className="cp-settings__error" role="alert">
                {addError}
              </p>
            )}
            <div className="cp-settings__actions">
              <button
                type="submit"
                disabled={!childName.trim() || !childDob || savingAdd}
                className="cp-button cp-button--primary"
              >
                <Plus size={16} aria-hidden="true" />
                {savingAdd ? 'Adding…' : 'Add child'}
              </button>
              {children.length > 0 && (
                <button type="button" className="cp-button cp-button--quiet" onClick={() => setAdding(false)}>
                  Cancel
                </button>
              )}
            </div>
          </form>
        </section>
      )}

      {children.length > 0 ? (
        <section className="cp-settings__card" aria-label="Children">
          <ul className="cp-settings__rows">
            {children.map((child, index) => {
              const link = child.schoolCalendar;
              const classStale = Boolean(link?.classTeacher) && link?.classIsCurrent === false;
              return (
                <li key={child.id} className="cp-settings__row">
                  <span className={`cp-settings__kid cp-settings__kid--${index % 4}`} aria-hidden="true">
                    {child.fullName.charAt(0)}
                  </span>
                  <div className="cp-settings__who">
                    <p className="cp-settings__name">
                      {child.fullName}
                      {link && !classStale && (
                        <span className="cp-settings__chip cp-settings__chip--teal">
                          <Link2 size={12} aria-hidden="true" />
                          School calendar linked
                        </span>
                      )}
                      {classStale && (
                        <span className="cp-settings__chip cp-settings__chip--amber">
                          <TriangleAlert size={12} aria-hidden="true" />
                          Check the class for this school year
                        </span>
                      )}
                    </p>
                    <p className="cp-settings__meta">{childSummary(child)}</p>
                    {child.medicalNotes && (
                      <p className="cp-settings__meta">Medical notes: {child.medicalNotes}</p>
                    )}
                  </div>
                  {onUpdateChild && (
                    <button
                      type="button"
                      className="cp-button cp-button--secondary cp-button--sm"
                      aria-label={`Edit ${child.fullName}`}
                      onClick={() => setEditingChildId(child.id)}
                    >
                      <Pencil size={14} aria-hidden="true" />
                      Edit
                    </button>
                  )}
                </li>
              );
            })}
          </ul>
        </section>
      ) : (
        !onAddChild && <p className="cp-settings__muted">No children have been added yet.</p>
      )}
    </>
  );
}
