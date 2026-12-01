// The address book's rules with no I/O: kind names and order, filtering, grouping, the links a
// card offers and the checks the form makes before the server makes them again.

import type { Contact, ContactKind, ContactMethod, ContactRequest } from '../../types/contacts';
import type { DocChild } from '../documents/documentText';

export interface KindInfo {
  key: ContactKind;
  label: string;
}

/** The fixed kinds, in the order the address book lists them. */
export const KINDS: KindInfo[] = [
  { key: 'SCHOOL', label: 'School' },
  { key: 'HEALTH', label: 'Health' },
  { key: 'ACTIVITY', label: 'Clubs & activities' },
  { key: 'CHILDCARE', label: 'Childcare' },
  { key: 'TUTORING', label: 'Tutoring' },
  { key: 'FAMILY', label: 'Family & friends' },
  { key: 'OTHER', label: 'Other' },
];

export const isKind = (value: unknown): value is ContactKind => KINDS.some((kind) => kind.key === value);

export const kindLabel = (kind: string | null | undefined): string =>
  KINDS.find((entry) => entry.key === kind)?.label ?? 'Other';

export const MAX_METHODS = 5;
export const NAME_MAX = 120;
export const ORGANISATION_MAX = 120;
export const ROLE_MAX = 80;
export const LABEL_MAX = 30;
export const ADDRESS_MAX = 300;
export const WEBSITE_MAX = 300;
export const NOTE_MAX = 1000;
const EMAIL_MAX = 254;

/** Who a contact is for: everyone, or one child (a whole-family contact counts for every child). */
export type ContactChildFilter = 'all' | string;

export const matchesChild = (contact: Contact, filter: ContactChildFilter): boolean =>
  filter === 'all' || contact.childIds.length === 0 || contact.childIds.includes(filter);

/** Lower case, accents dropped and runs of space collapsed, applied to the query and the text alike. */
export const normalise = (text: string): string =>
  text.normalize('NFKD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/\s+/g, ' ').trim();

const digitsOf = (text: string) => text.replace(/\D/g, '');

/**
 * Free-text search over name, organisation, role, phone numbers and email addresses. Every word
 * must match somewhere. A number matches however it was spaced: "07700900123" finds
 * "07700 900123".
 */
export const matchesSearch = (contact: Contact, query: string): boolean => {
  const needle = normalise(query);
  if (!needle) return true;
  const phones = contact.phones.map((phone) => phone.value);
  const haystack = normalise([
    contact.name,
    contact.organisation ?? '',
    contact.role ?? '',
    ...phones,
    ...phones.map(digitsOf),
    ...contact.emails.map((email) => email.value),
  ].join(' '));
  return needle.split(' ').every((word) => haystack.includes(word));
};

/** The book's groups: kinds in their fixed order, then by name within each. Empty kinds are left out. */
export function groupByKind(contacts: Contact[]) {
  return KINDS.map((kind) => ({
    kind,
    contacts: contacts
      .filter((contact) => (isKind(contact.kind) ? contact.kind : 'OTHER') === kind.key)
      .sort((a, b) => a.name.localeCompare(b.name, 'en-GB', { sensitivity: 'base' })),
  })).filter((group) => group.contacts.length > 0);
}

/** "Class teacher · Kilmorie Primary School", or whichever half there is. */
export const roleLine = (contact: Pick<Contact, 'role' | 'organisation'>): string =>
  [contact.role, contact.organisation].filter((part) => part && part.trim()).join(' · ');

/** A tel: link with the spacing and punctuation dropped; a leading + is kept. */
export const telHref = (number: string): string => `tel:${number.trim().replace(/[^\d+]/g, '')}`;

export const mailtoHref = (address: string): string => `mailto:${address.trim()}`;

/**
 * The website as a link, only when it parses as http or https with a host. Checked on the parsed
 * protocol, never by prefix, so a stored `javascript:` address can never become a link.
 */
export function safeWebsite(url: string | null | undefined): string | null {
  if (!url) return null;
  try {
    const parsed = new URL(url.trim());
    if ((parsed.protocol === 'http:' || parsed.protocol === 'https:') && parsed.hostname) return parsed.href;
  } catch {
    // Not a URL at all: shown as text in the drawer, never as a link.
  }
  return null;
}

/** The host of a website for a short label: "hillyfieldsfc.co.uk". */
export const websiteHost = (href: string): string => {
  try {
    return new URL(href).hostname.replace(/^www\./, '');
  } catch {
    return href;
  }
};

const PHONE_CHARS = /^[\d +().-]{3,30}$/;
/** Bounded: the length is checked before this runs, and no quantified group can overlap another. */
const EMAIL_SHAPE = /^[^\s@]+@[^\s@.]+(\.[^\s@.]+)+$/;
/** A scheme such as "javascript:" or "https:", but not "example.com:8080". */
const HAS_SCHEME = /^[a-z][a-z\d+.-]*:(?!\d)/i;

export const isPhone = (value: string): boolean =>
  PHONE_CHARS.test(value) && digitsOf(value).length >= 3;

export const isEmail = (value: string): boolean => value.length <= EMAIL_MAX && EMAIL_SHAPE.test(value);

/** A website as the server will store it: a bare "example.com" becomes https://example.com. */
export function websiteValue(input: string): string | null {
  const value = input.trim();
  if (!value) return null;
  const candidate = HAS_SCHEME.test(value) ? value : `https://${value}`;
  return safeWebsite(candidate) ? candidate : null;
}

/** One phone or email row in the form. */
export interface MethodRow {
  label: string;
  value: string;
}

export interface ContactFormValues {
  kind: ContactKind;
  name: string;
  organisation: string;
  role: string;
  childIds: string[];
  phones: MethodRow[];
  emails: MethodRow[];
  address: string;
  website: string;
  note: string;
}

const row = (method?: ContactMethod): MethodRow => ({ label: method?.label ?? '', value: method?.value ?? '' });

export function formValues(contact?: Contact | null): ContactFormValues {
  if (!contact) {
    return {
      kind: 'SCHOOL', name: '', organisation: '', role: '', childIds: [],
      phones: [row()], emails: [row()], address: '', website: '', note: '',
    };
  }
  return {
    kind: isKind(contact.kind) ? contact.kind : 'OTHER',
    name: contact.name,
    organisation: contact.organisation ?? '',
    role: contact.role ?? '',
    childIds: contact.childIds,
    phones: contact.phones.length ? contact.phones.map(row) : [row()],
    emails: contact.emails.length ? contact.emails.map(row) : [row()],
    address: contact.address ?? '',
    website: contact.website ?? '',
    note: contact.note ?? '',
  };
}

/** The rows that say something: a row with neither label nor value is an unused blank. */
const filledRows = (rows: MethodRow[]) => rows.filter((entry) => entry.label.trim() || entry.value.trim());

/** What is wrong with the form, in the parent's words, or null when it can be sent. */
export function contactProblem(values: ContactFormValues): string | null {
  const name = values.name.trim();
  if (!name) return 'Give the contact a name.';
  if (name.length > NAME_MAX) return `Keep the name to ${NAME_MAX} characters.`;
  if (values.organisation.trim().length > ORGANISATION_MAX) return `Keep the organisation to ${ORGANISATION_MAX} characters.`;
  if (values.role.trim().length > ROLE_MAX) return `Keep the role to ${ROLE_MAX} characters.`;
  const phones = filledRows(values.phones);
  const emails = filledRows(values.emails);
  if (phones.length > MAX_METHODS) return `Keep to ${MAX_METHODS} phone numbers.`;
  if (emails.length > MAX_METHODS) return `Keep to ${MAX_METHODS} email addresses.`;
  for (const phone of phones) {
    if (!phone.value.trim()) return `Add the number for "${phone.label.trim()}", or remove that row.`;
    if (!isPhone(phone.value.trim())) return `"${phone.value.trim()}" doesn't look like a phone number.`;
    if (phone.label.trim().length > LABEL_MAX) return `Keep phone labels to ${LABEL_MAX} characters.`;
  }
  for (const email of emails) {
    if (!email.value.trim()) return `Add the address for "${email.label.trim()}", or remove that row.`;
    if (!isEmail(email.value.trim())) return `"${email.value.trim()}" doesn't look like an email address.`;
    if (email.label.trim().length > LABEL_MAX) return `Keep email labels to ${LABEL_MAX} characters.`;
  }
  if (values.address.trim().length > ADDRESS_MAX) return `Keep the address to ${ADDRESS_MAX} characters.`;
  const website = values.website.trim();
  if (website.length > WEBSITE_MAX) return `Keep the website to ${WEBSITE_MAX} characters.`;
  if (website && !websiteValue(website)) return 'The website must be a web address, like https://example.com.';
  if (values.note.trim().length > NOTE_MAX) return `Keep the note to ${NOTE_MAX.toLocaleString('en-GB')} characters.`;
  if (!phones.length && !emails.length && !values.address.trim() && !website) {
    return 'Add a phone number, email, address or website';
  }
  return null;
}

const methods = (rows: MethodRow[]): ContactMethod[] =>
  filledRows(rows).map((entry) => ({ label: entry.label.trim() || null, value: entry.value.trim() }));

const orNull = (text: string) => text.trim() || null;

/** The request body for create and edit (edit adds the version it was looking at). */
export const contactRequest = (values: ContactFormValues, children: DocChild[]): ContactRequest => ({
  // Only this family's children, in the order the family lists them.
  childIds: children.filter((child) => values.childIds.includes(child.id)).map((child) => child.id),
  kind: values.kind,
  name: values.name.trim(),
  organisation: orNull(values.organisation),
  role: orNull(values.role),
  phones: methods(values.phones),
  emails: methods(values.emails),
  address: orNull(values.address),
  website: values.website.trim() ? websiteValue(values.website) : null,
  note: orNull(values.note),
});
