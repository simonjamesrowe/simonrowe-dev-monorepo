import type { DocChild } from '../documents/documentText';
import { joinNames } from '../documents/documentText';
import {
  CONCERN_CATEGORIES,
  categoryLabel,
  type Concern,
  type ConcernContent,
  type ConcernRequest,
  type ConcernSource,
} from '../../types/concerns';

export const TITLE_MAX = 120;
export const WHAT_HAPPENED_MAX = 10000;
export const CHILD_WORDS_MAX = 4000;
export const ACTION_TAKEN_MAX = 4000;
export const CATEGORY_MAX = 40;
/** The form's value for "my own category". */
export const OWN_CATEGORY = 'OWN';

/** The form's state: strings for every input, so nothing is ever uncontrolled. */
export interface ConcernFormValues {
  occurredOn: string;
  occurredTime: string;
  timeApproximate: boolean;
  childIds: string[];
  /** A suggested key, {@link OWN_CATEGORY}, or '' for none. */
  category: string;
  ownCategory: string;
  /** '' when nobody is chosen. */
  custodyParentId: string;
  /** Whether the parent chose who had the children, so the calendar stops filling it in. */
  custodyChosen: boolean;
  source: ConcernSource | '';
  title: string;
  whatHappened: string;
  childWords: string;
  actionTaken: string;
}

const pad = (value: number) => String(value).padStart(2, '0');

/** A new entry: today, now, about. */
export function blankValues(now: Date, children: DocChild[]): ConcernFormValues {
  return {
    occurredOn: `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`,
    occurredTime: `${pad(now.getHours())}:${pad(now.getMinutes())}`,
    timeApproximate: true,
    childIds: children.length === 1 ? [children[0].id] : [],
    category: '',
    ownCategory: '',
    custodyParentId: '',
    custodyChosen: false,
    source: '',
    title: '',
    whatHappened: '',
    childWords: '',
    actionTaken: '',
  };
}

/** An entry's words, ready to correct. */
export function formValues(content: ConcernContent): ConcernFormValues {
  const known = CONCERN_CATEGORIES.some((item) => item.key === content.category);
  return {
    occurredOn: content.occurredOn,
    occurredTime: content.occurredTime ?? '',
    timeApproximate: content.timeApproximate,
    childIds: content.childIds,
    category: !content.category ? '' : known ? content.category : OWN_CATEGORY,
    ownCategory: content.category && !known ? content.category : '',
    custodyParentId: content.custodyParentId ?? '',
    custodyChosen: true,
    source: content.source ?? '',
    title: content.title,
    whatHappened: content.whatHappened,
    childWords: content.childWords ?? '',
    actionTaken: content.actionTaken ?? '',
  };
}

const orNull = (value: string) => (value.trim() ? value.trim() : null);

export function concernRequest(values: ConcernFormValues): ConcernRequest {
  return {
    occurredOn: values.occurredOn,
    occurredTime: orNull(values.occurredTime),
    timeApproximate: !!values.occurredTime.trim() && values.timeApproximate,
    childIds: values.childIds,
    category: values.category === OWN_CATEGORY ? orNull(values.ownCategory) : orNull(values.category),
    custodyParentId: orNull(values.custodyParentId),
    source: values.source || null,
    title: values.title.trim(),
    whatHappened: values.whatHappened.trim(),
    childWords: orNull(values.childWords),
    actionTaken: orNull(values.actionTaken),
  };
}

/** The first thing stopping the form saving, or null. Mirrors the server's checks. */
export function concernProblem(values: ConcernFormValues, today: string): string | null {
  if (!values.occurredOn) return 'Say which day it happened.';
  if (values.occurredOn > today) return "That date hasn't happened yet.";
  if (values.childIds.length === 0) return 'Choose which children this is about.';
  if (!values.title.trim()) return 'Give it a short summary.';
  if (!values.whatHappened.trim()) return 'Write down what happened.';
  if (values.category === OWN_CATEGORY && !values.ownCategory.trim()) return 'Name your category, or choose one.';
  return null;
}

const atNoon = (ymd: string) => new Date(`${ymd.slice(0, 10)}T12:00:00`);

/** "Sun 13 Dec 2026, about 16:00". */
export function happenedText(content: Pick<ConcernContent, 'occurredOn' | 'occurredTime' | 'timeApproximate'>): string {
  const date = atNoon(content.occurredOn);
  const day = Number.isNaN(date.getTime())
    ? content.occurredOn
    : date.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' });
  if (!content.occurredTime) return day;
  return `${day}, ${content.timeApproximate ? 'about ' : ''}${content.occurredTime}`;
}

/** "13 Dec 2026, 18:12", for times the server set. */
export function stampText(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return `${date.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })}, ${date.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}`;
}

export const childNames = (ids: string[], children: DocChild[]): string =>
  joinNames(children.filter((child) => ids.includes(child.id)).map((child) => child.firstName));

export const sizeText = (bytes: number): string => {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
};

export type ConcernFilter = 'all' | string;

/** A chip's filter: a child id, `cat:<category>`, or everything. */
export function matchesFilter(concern: Concern, filter: ConcernFilter): boolean {
  if (filter === 'all') return true;
  if (filter.startsWith('cat:')) return (concern.content.category ?? '') === filter.slice(4);
  return concern.content.childIds.includes(filter);
}

/** The categories in use, in the suggested order first, then the parent's own by name. */
export function categoriesInUse(concerns: Concern[]): { key: string; label: string }[] {
  const used = new Set(concerns.map((concern) => concern.content.category).filter((value): value is string => !!value));
  const suggested = CONCERN_CATEGORIES.filter((item) => used.has(item.key));
  const own = [...used]
    .filter((value) => !CONCERN_CATEGORIES.some((item) => item.key === value))
    .sort((a, b) => a.localeCompare(b))
    .map((value) => ({ key: value, label: categoryLabel(value) ?? value }));
  return [...suggested, ...own];
}

/** The files a reader can still open. */
export const liveEvidence = (concern: Concern) => concern.evidence.filter((file) => !file.removedAt);

/** Short fingerprint for display: first and last four characters. */
export const shortHash = (sha256: string) => `${sha256.slice(0, 4)}…${sha256.slice(-4)}`;
