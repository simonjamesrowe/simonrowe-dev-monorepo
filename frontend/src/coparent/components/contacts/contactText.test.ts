import { describe, expect, it } from 'vitest';

import type { Contact } from '../../types/contacts';

import {
  contactProblem,
  formValues,
  groupByKind,
  isEmail,
  isPhone,
  matchesChild,
  matchesSearch,
  safeWebsite,
  telHref,
  websiteValue,
} from './contactText';

const contact = (overrides: Partial<Contact>): Contact => ({
  id: 'x', familyId: 'f', childIds: [], kind: 'OTHER', name: 'Someone', organisation: null, role: null,
  phones: [], emails: [], address: null, website: null, note: null, archivedAt: null, archivedBy: null,
  createdBy: 'p', createdAt: '2026-11-02T10:00:00Z', updatedAt: '2026-11-02T10:00:00Z', version: 1,
  ...overrides,
});

describe('contact links', () => {
  it('drops spacing and punctuation from a tel: link, keeping a leading +', () => {
    expect(telHref(' 020 8690 1234 ')).toBe('tel:02086901234');
    expect(telHref('+44 (0)7700 900-123')).toBe('tel:+4407700900123');
  });

  it('links a website only for http or https with a host, by parsed protocol', () => {
    expect(safeWebsite('https://example.com/a')).toBe('https://example.com/a');
    expect(safeWebsite('http://example.com')).toBe('http://example.com/');
    expect(safeWebsite('javascript:alert(1)')).toBeNull();
    expect(safeWebsite('httpsx://example.com')).toBeNull();
    expect(safeWebsite('mailto:a@example.com')).toBeNull();
    expect(safeWebsite('example.com')).toBeNull();
    expect(safeWebsite(null)).toBeNull();
  });

  it('stores a bare domain as https, and refuses any other scheme', () => {
    expect(websiteValue('example.com')).toBe('https://example.com');
    expect(websiteValue('example.com:8080/club')).toBe('https://example.com:8080/club');
    expect(websiteValue('http://example.com')).toBe('http://example.com');
    expect(websiteValue('javascript:alert(1)')).toBeNull();
    expect(websiteValue('data:text/html,hi')).toBeNull();
    expect(websiteValue('  ')).toBeNull();
  });
});

describe('phone and email shapes', () => {
  it('accepts numbers as people write them and needs three digits', () => {
    expect(isPhone('020 8690 1234')).toBe(true);
    expect(isPhone('+44 (0)7700 900-123')).toBe(true);
    expect(isPhone('999')).toBe(true);
    expect(isPhone('12')).toBe(false);
    expect(isPhone('+ ( ) -')).toBe(false);
    expect(isPhone('call me')).toBe(false);
    expect(isPhone('1'.repeat(31))).toBe(false);
  });

  it('accepts a local@domain.tld address only', () => {
    expect(isEmail('first.last@mail.example.co.uk')).toBe(true);
    expect(isEmail('a@b')).toBe(false);
    expect(isEmail('a b@example.com')).toBe(false);
    expect(isEmail('a@@example.com')).toBe(false);
    expect(isEmail(`${'a'.repeat(250)}@example.com`)).toBe(false);
  });

  it('answers quickly on long hostile input', () => {
    const hostile = `${'a.'.repeat(50_000)}@`;
    const started = performance.now();
    expect(isEmail(hostile)).toBe(false);
    expect(isPhone(hostile)).toBe(false);
    expect(websiteValue(`${'a:'.repeat(50_000)}`)).toBeNull();
    expect(performance.now() - started).toBeLessThan(500);
  });
});

describe('filtering and grouping', () => {
  const dave = contact({
    id: 'd', kind: 'ACTIVITY', childIds: ['leo'], name: 'Coach Dave', organisation: 'Hilly Fields FC',
    role: 'Under 9s coach', phones: [{ label: 'Mobile', value: '07700 900123' }],
    emails: [{ label: null, value: 'Dave@Example.com' }],
  });
  const office = contact({ id: 'o', kind: 'SCHOOL', name: 'Zoë at the office' });

  it('shows a whole-family contact under every child', () => {
    expect(matchesChild(office, 'mia')).toBe(true);
    expect(matchesChild(dave, 'mia')).toBe(false);
    expect(matchesChild(dave, 'leo')).toBe(true);
    expect(matchesChild(dave, 'all')).toBe(true);
  });

  it('searches every field, normalising case, accents and spacing on both sides', () => {
    expect(matchesSearch(dave, 'hilly  FIELDS')).toBe(true);
    expect(matchesSearch(dave, 'under 9s')).toBe(true);
    expect(matchesSearch(dave, '07700900123')).toBe(true);
    expect(matchesSearch(dave, '900 123')).toBe(true);
    expect(matchesSearch(dave, 'dave@example')).toBe(true);
    expect(matchesSearch(office, 'zoe')).toBe(true);
    expect(matchesSearch(office, 'ZOË')).toBe(true);
    expect(matchesSearch(dave, 'dave dentist')).toBe(false);
  });

  it('groups by kind in display order and by name within', () => {
    const groups = groupByKind([
      contact({ id: '1', kind: 'FAMILY', name: 'granny' }),
      contact({ id: '2', kind: 'SCHOOL', name: 'Office' }),
      contact({ id: '3', kind: 'FAMILY', name: 'Grandad' }),
    ]);
    expect(groups.map((group) => [group.kind.key, group.contacts.map((entry) => entry.name)])).toEqual([
      ['SCHOOL', ['Office']],
      ['FAMILY', ['Grandad', 'granny']],
    ]);
  });
});

describe('contactProblem', () => {
  const values = (overrides: Partial<ReturnType<typeof formValues>>) => ({ ...formValues(null), name: 'Club', ...overrides });

  it('needs a name and some way to reach them', () => {
    expect(contactProblem(values({ name: ' ' }))).toBe('Give the contact a name.');
    expect(contactProblem(values({}))).toBe('Add a phone number, email, address or website');
    expect(contactProblem(values({ address: '1 High St' }))).toBeNull();
    expect(contactProblem(values({ website: 'club.example' }))).toBeNull();
  });

  it('refuses a label with no number, and more than five rows', () => {
    expect(contactProblem(values({ phones: [{ label: 'Mobile', value: '' }] })))
      .toBe('Add the number for "Mobile", or remove that row.');
    const six = Array.from({ length: 6 }, () => ({ label: '', value: '020 8690 1234' }));
    expect(contactProblem(values({ phones: six }))).toBe('Keep to 5 phone numbers.');
  });
});
