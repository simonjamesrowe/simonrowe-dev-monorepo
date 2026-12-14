/** How the parent knows what happened. */
export type ConcernSource = 'SAW' | 'CHILD_TOLD' | 'SOMEONE_ELSE';

/** The words of an entry, as written. */
export interface ConcernContent {
  /** `YYYY-MM-DD`. */
  occurredOn: string;
  /** `HH:mm`, or null when the time is not known. */
  occurredTime: string | null;
  timeApproximate: boolean;
  childIds: string[];
  /** A suggested category key, or the parent's own words. */
  category: string | null;
  /** Who had the children then. */
  custodyParentId: string | null;
  source: ConcernSource | null;
  title: string;
  whatHappened: string;
  childWords: string | null;
  actionTaken: string | null;
}

/** A file kept as evidence. A removed one stays listed and can no longer be opened. */
export interface ConcernEvidence {
  id: string;
  fileName: string;
  mimeType: string;
  size: number;
  /** Taken from the bytes on upload. */
  sha256: string;
  uploadedAt: string;
  removedAt: string | null;
}

/** Earlier words, and when an edit replaced them. */
export interface ConcernRevision {
  replacedAt: string;
  content: ConcernContent;
}

export interface Concern {
  id: string;
  content: ConcernContent;
  evidence: ConcernEvidence[];
  revisionCount: number;
  /** Present on a single entry only. */
  revisions?: ConcernRevision[];
  /** Set by the server when the entry was first saved; never changes. */
  recordedAt: string;
  updatedAt: string;
  version: number;
}

export type ConcernRequest = ConcernContent;

/** The suggested categories. A parent may also write their own. */
export const CONCERN_CATEGORIES: { key: string; label: string }[] = [
  { key: 'SUPERVISION_SAFETY', label: 'Supervision & safety' },
  { key: 'HEALTH', label: 'Health' },
  { key: 'SCHOOL', label: 'School' },
  { key: 'HANDOVER_CONTACT', label: 'Handover & contact' },
  { key: 'COMMUNICATION', label: 'Communication' },
  { key: 'WELLBEING', label: 'Emotional wellbeing' },
];

/** A category's label: a suggested one's name, or the parent's own words. */
export function categoryLabel(category: string | null | undefined): string | null {
  if (!category) return null;
  return CONCERN_CATEGORIES.find((item) => item.key === category)?.label ?? category;
}

export const SOURCE_LABELS: Record<ConcernSource, string> = {
  SAW: 'I saw it',
  CHILD_TOLD: 'Child told me',
  SOMEONE_ELSE: 'Someone else told me',
};
