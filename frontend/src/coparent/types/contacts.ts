// The wire shapes of the family address book (spec 058). Ids are strings, instants ISO-8601 UTC.

export type ContactKind = 'SCHOOL' | 'HEALTH' | 'ACTIVITY' | 'CHILDCARE' | 'TUTORING' | 'FAMILY' | 'OTHER';

/** One phone number or email address, with an optional label ("Mobile", "Office"). */
export interface ContactMethod {
  label: string | null;
  value: string;
}

export type ContactHistoryAction = 'CREATED' | 'EDITED' | 'ARCHIVED' | 'RESTORED';

export interface ContactHistoryItem {
  action: ContactHistoryAction;
  parentId: string | null;
  at: string;
}

export interface Contact {
  id: string;
  familyId: string;
  /** Empty means the whole family. */
  childIds: string[];
  kind: ContactKind;
  /** The person or the place: "Coach Dave", "Kilmorie office". */
  name: string;
  organisation: string | null;
  role: string | null;
  phones: ContactMethod[];
  emails: ContactMethod[];
  /** May contain newlines. */
  address: string | null;
  /** An http(s) URL with a host. */
  website: string | null;
  note: string | null;
  archivedAt: string | null;
  archivedBy: string | null;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
  version: number;
  /** Only on the single-contact read. */
  history?: ContactHistoryItem[];
}

/** What create and edit send. `version` is sent by edit only. */
export interface ContactRequest {
  childIds: string[];
  kind: ContactKind;
  name: string;
  organisation: string | null;
  role: string | null;
  phones: ContactMethod[];
  emails: ContactMethod[];
  address: string | null;
  website: string | null;
  note: string | null;
  version?: number;
}
