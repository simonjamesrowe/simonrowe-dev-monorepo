import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { ToastProvider } from '../components/ui/ToastProvider';
import * as apiHooks from '../hooks/api';
import * as contactHooks from '../hooks/api/useContacts';
import { familyWith, viewerMembership } from '../test/memberships';
import type { Contact } from '../types/contacts';

import ContactsPage from './ContactsPage';

vi.mock('../hooks/api', () => ({
  useFamilies: vi.fn(),
  useCurrentParentId: vi.fn(),
  useParentsWithInvited: vi.fn(),
  useChildren: vi.fn(),
}));

vi.mock('../hooks/api/useContacts', () => ({
  useContacts: vi.fn(),
  useContact: vi.fn(),
  useCreateContact: vi.fn(),
  useUpdateContact: vi.fn(),
  useArchiveContact: vi.fn(),
}));

const query = <T,>(data: T) => ({ data, isLoading: false, isError: false, refetch: vi.fn() }) as never;
const mutation = (mutateAsync: ReturnType<typeof vi.fn>) => ({ mutateAsync, isPending: false }) as never;

const alex = { id: 'alex', familyId: 'fam', fullName: 'Alex Morgan', role: 'primary' as const, status: 'active' };
const sam = { id: 'sam', familyId: 'fam', fullName: 'Sam Taylor', role: 'co-parent' as const, status: 'active' };
const kids = [
  { id: 'c1', familyId: 'fam', fullName: 'Mia Morgan-Taylor', dateOfBirth: '2015-06-20' },
  { id: 'c2', familyId: 'fam', fullName: 'Leo Morgan-Taylor', dateOfBirth: '2019-04-11' },
];

const contact = (overrides: Partial<Contact>): Contact => ({
  id: 'x',
  familyId: 'fam',
  childIds: [],
  kind: 'OTHER',
  name: 'Someone',
  organisation: null,
  role: null,
  phones: [],
  emails: [],
  address: null,
  website: null,
  note: null,
  archivedAt: null,
  archivedBy: null,
  createdBy: 'alex',
  createdAt: '2026-11-02T10:00:00Z',
  updatedAt: '2026-11-02T10:00:00Z',
  version: 4,
  ...overrides,
});

const office = contact({
  id: 'k1', kind: 'SCHOOL', name: 'Kilmorie office', organisation: 'Kilmorie Primary School',
  phones: [{ label: 'Office', value: '020 8690 1234' }],
  emails: [{ label: null, value: 'admin@kilmorie.example.org' }],
  website: 'https://kilmorie.example.org/',
});
const teacher = contact({
  id: 'k2', kind: 'SCHOOL', childIds: ['c1'], name: 'Ms Okafor', role: 'Class teacher',
  organisation: 'Kilmorie Primary School', emails: [{ label: 'School', value: 'okafor@kilmorie.example.org' }],
});
const coach = contact({
  id: 'k3', kind: 'ACTIVITY', childIds: ['c2'], name: 'Coach Dave', role: 'Under 9s coach', organisation: 'Hilly Fields FC',
  phones: [{ label: 'Mobile', value: '+44 (0)7700 900-123' }],
  // A stored address that is not http(s) must never become a link.
  website: 'javascript:alert(1)',
  note: 'Text, do not call',
});
const gp = contact({
  id: 'k4', kind: 'HEALTH', name: 'Dr Rao', organisation: 'Brockley Surgery', address: '1 Brockley Rise\nLondon SE4',
});
const granny = contact({
  id: 'k5', kind: 'FAMILY', childIds: ['c1', 'c2'], name: 'Granny Jo', phones: [{ label: null, value: '01632 960 111' }],
});
const archivedTutor = contact({
  id: 'k9', kind: 'TUTORING', name: 'Old maths tutor', phones: [{ label: null, value: '07700 900999' }],
  archivedAt: '2026-11-05T09:00:00Z', archivedBy: 'sam',
});

const create = vi.fn();
const update = vi.fn();
const archive = vi.fn();
const refetch = vi.fn();

let current: Contact[];
let archivedList: Contact[];

const renderPage = (path = '/contacts') =>
  render(
    <ToastProvider>
      <MemoryRouter initialEntries={[path]}>
        <ContactsPage />
      </MemoryRouter>
    </ToastProvider>,
  );

const cardNames = () => screen.queryAllByRole('article').map((card) => within(card).getAllByRole('button')[0].textContent);

describe('ContactsPage', () => {
  beforeEach(() => {
    current = [office, teacher, coach, gp, granny];
    archivedList = [archivedTutor];
    [create, update, archive, refetch].forEach((fn) => fn.mockReset());
    create.mockImplementation(async ({ details }) => contact({ id: 'new', ...details }));
    update.mockImplementation(async ({ details }) => contact({ id: 'k2', ...details }));
    archive.mockResolvedValue(teacher);

    vi.mocked(apiHooks.useFamilies).mockReturnValue(query([{ id: 'fam', name: 'Family' }]));
    vi.mocked(apiHooks.useCurrentParentId).mockReturnValue('alex');
    vi.mocked(apiHooks.useParentsWithInvited).mockReturnValue(query([alex, sam]));
    vi.mocked(apiHooks.useChildren).mockReturnValue(query(kids));
    vi.mocked(contactHooks.useContacts).mockImplementation(
      (_familyId, archived) => query(archived ? archivedList : current),
    );
    vi.mocked(contactHooks.useContact).mockReturnValue({ ...(query(undefined) as object), refetch } as never);
    vi.mocked(contactHooks.useCreateContact).mockReturnValue(mutation(create));
    vi.mocked(contactHooks.useUpdateContact).mockReturnValue(mutation(update));
    vi.mocked(contactHooks.useArchiveContact).mockReturnValue(mutation(archive));
  });

  it('groups contacts by kind in the fixed order, each with who it is for', () => {
    renderPage();

    expect(screen.getByRole('heading', { name: 'Contacts' })).toBeInTheDocument();
    const headings = screen.getAllByRole('heading', { level: 2 }).map((heading) => heading.textContent);
    expect(headings).toEqual([' School 2', ' Health 1', ' Clubs & activities 1', ' Family & friends 1']);

    const school = within(screen.getByRole('region', { name: /School/ }));
    // A child's dot carries their initial, so "Mia" reads "MMia" in the text.
    expect(school.getAllByRole('article').map((card) => within(card).getAllByRole('button')[0].textContent))
      .toEqual([
        expect.stringContaining('Kilmorie officeKilmorie Primary SchoolWhole family'),
        expect.stringContaining('Ms OkaforClass teacher · Kilmorie Primary SchoolMMia'),
      ]);
    expect(within(screen.getByRole('region', { name: /Family & friends/ })).getByText('Mia and Leo')).toBeInTheDocument();
  });

  it('offers one-tap call, email and website links with safe addresses', () => {
    renderPage();

    expect(screen.getByRole('link', { name: 'Call Kilmorie office' })).toHaveAttribute('href', 'tel:02086901234');
    expect(screen.getByRole('link', { name: 'Call Coach Dave' })).toHaveAttribute('href', 'tel:+4407700900123');
    expect(screen.getByRole('link', { name: 'Email Ms Okafor' })).toHaveAttribute('href', 'mailto:okafor@kilmorie.example.org');
    const website = screen.getByRole('link', { name: "Open Kilmorie office's website" });
    expect(website).toHaveAttribute('href', 'https://kilmorie.example.org/');
    expect(website).toHaveAttribute('target', '_blank');
    expect(website).toHaveAttribute('rel', 'noopener noreferrer');
    // Coach Dave's stored website is javascript:, so it is no link at all.
    expect(screen.queryByRole('link', { name: "Open Coach Dave's website" })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Call Dr Rao' })).not.toBeInTheDocument();
  });

  it('copies a number and says so', async () => {
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByRole('button', { name: "Copy Kilmorie office's number" }));

    expect(await navigator.clipboard.readText()).toBe('020 8690 1234');
    expect(screen.getByRole('button', { name: 'Copied' })).toBeInTheDocument();
  });

  it('searches names, organisations, roles, numbers and emails, ignoring case and spacing', async () => {
    const user = userEvent.setup();
    renderPage();
    const search = screen.getByRole('searchbox', { name: 'Search contacts' });

    await user.type(search, 'HILLY fields');
    expect(cardNames()).toEqual([expect.stringContaining('Coach Dave')]);

    await user.clear(search);
    await user.type(search, 'class teacher');
    expect(cardNames()).toEqual([expect.stringContaining('Ms Okafor')]);

    await user.clear(search);
    await user.type(search, '02086901234');
    expect(cardNames()).toEqual([expect.stringContaining('Kilmorie office')]);

    await user.clear(search);
    await user.type(search, 'okafor@KILMORIE');
    expect(cardNames()).toEqual([expect.stringContaining('Ms Okafor')]);

    await user.clear(search);
    await user.type(search, 'nobody like this');
    expect(screen.getByText('Nothing matches.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Clear the search' }));
    expect(cardNames()).toHaveLength(5);
  });

  it('filters by child, keeping whole-family contacts under every child', async () => {
    const user = userEvent.setup();
    renderPage();
    const chips = within(screen.getByRole('group', { name: 'Show contacts for' }));
    expect(chips.getByRole('button', { name: /All 5/ })).toHaveAttribute('aria-pressed', 'true');

    await user.click(chips.getByRole('button', { name: /Leo 4/ }));
    expect(cardNames()).toHaveLength(4);
    expect(screen.queryByText('Ms Okafor')).not.toBeInTheDocument();
    expect(screen.getByText('Kilmorie office')).toBeInTheDocument();
    expect(screen.getByText('Dr Rao')).toBeInTheDocument();
    expect(screen.getByText('Coach Dave')).toBeInTheDocument();

    await user.click(chips.getByRole('button', { name: /Mia 4/ }));
    expect(screen.getByText('Ms Okafor')).toBeInTheDocument();
    expect(screen.queryByText('Coach Dave')).not.toBeInTheDocument();
  });

  it('shows archived contacts under their own toggle', async () => {
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getByRole('button', { name: /Archived 1/ }));

    expect(screen.getByText(/hidden from the address book but never deleted/)).toBeInTheDocument();
    expect(screen.getByText('Old maths tutor')).toBeInTheDocument();
    expect(screen.queryByText('Kilmorie office')).not.toBeInTheDocument();
  });

  it('shows an empty state with a way to add the first contact', async () => {
    const user = userEvent.setup();
    current = [];
    archivedList = [];
    renderPage();

    expect(screen.getByRole('heading', { name: 'No contacts yet' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add contact' }));
    expect(await screen.findByRole('dialog', { name: 'Add a contact' })).toBeInTheDocument();
  });

  it('refuses a contact with no way to reach them, then adds one with a number', async () => {
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getAllByRole('button', { name: /^Add contact/ })[0]);
    const drawer = within(await screen.findByRole('dialog', { name: 'Add a contact' }));
    await user.selectOptions(drawer.getByLabelText('Kind'), 'CHILDCARE');
    await user.type(drawer.getByLabelText('Name'), 'Sophie');
    await user.type(drawer.getByLabelText('Role (optional)'), 'Childminder');
    await user.click(drawer.getByRole('button', { name: 'Add contact' }));

    expect(drawer.getByRole('alert')).toHaveTextContent('Add a phone number, email, address or website');
    expect(create).not.toHaveBeenCalled();

    await user.type(drawer.getByLabelText('Phone 1 number'), '07700 900456');
    await user.type(drawer.getByLabelText('Phone 1 label'), 'Mobile');
    await user.click(drawer.getByRole('checkbox', { name: 'Leo' }));
    await user.type(drawer.getByLabelText('Website (optional)'), 'sophieschildcare.example');
    await user.click(drawer.getByRole('button', { name: 'Add contact' }));

    expect(create).toHaveBeenCalledWith({
      familyId: 'fam',
      details: {
        childIds: ['c2'], kind: 'CHILDCARE', name: 'Sophie', organisation: null, role: 'Childminder',
        phones: [{ label: 'Mobile', value: '07700 900456' }], emails: [], address: null,
        website: 'https://sophieschildcare.example', note: null,
      },
    });
  });

  it('checks phone and email shapes and the website scheme before sending', async () => {
    const user = userEvent.setup();
    renderPage();

    await user.click(screen.getAllByRole('button', { name: /^Add contact/ })[0]);
    const drawer = within(await screen.findByRole('dialog', { name: 'Add a contact' }));
    await user.type(drawer.getByLabelText('Name'), 'Club');
    await user.type(drawer.getByLabelText('Phone 1 number'), 'call me');
    await user.click(drawer.getByRole('button', { name: 'Add contact' }));
    expect(drawer.getByRole('alert')).toHaveTextContent('"call me" doesn\'t look like a phone number.');

    await user.clear(drawer.getByLabelText('Phone 1 number'));
    await user.type(drawer.getByLabelText('Email 1 address'), 'not-an-email');
    await user.click(drawer.getByRole('button', { name: 'Add contact' }));
    expect(drawer.getByRole('alert')).toHaveTextContent('"not-an-email" doesn\'t look like an email address.');

    await user.clear(drawer.getByLabelText('Email 1 address'));
    await user.type(drawer.getByLabelText('Website (optional)'), 'javascript:alert(1)');
    await user.click(drawer.getByRole('button', { name: 'Add contact' }));
    expect(drawer.getByRole('alert')).toHaveTextContent('The website must be a web address');
    expect(create).not.toHaveBeenCalled();
  });

  it('opens a deep-linked contact with every number, its history and Archive', async () => {
    const user = userEvent.setup();
    vi.mocked(contactHooks.useContact).mockReturnValue({
      ...(query({
        ...coach,
        history: [
          { action: 'CREATED', parentId: 'alex', at: '2026-11-02T10:00:00Z' },
          { action: 'EDITED', parentId: 'sam', at: '2026-11-20T10:00:00Z' },
        ],
      }) as object),
      refetch,
    } as never);
    renderPage('/contacts?contact=k3');

    const drawer = within(await screen.findByRole('dialog', { name: 'Coach Dave' }));
    expect(drawer.getByText('Clubs & activities · Under 9s coach · Hilly Fields FC')).toBeInTheDocument();
    expect(drawer.getByRole('link', { name: 'Call +44 (0)7700 900-123' })).toHaveAttribute('href', 'tel:+4407700900123');
    expect(drawer.getByText('Added by you')).toBeInTheDocument();
    expect(drawer.getByText('Edited by Sam')).toBeInTheDocument();
    expect(drawer.getByText('javascript:alert(1)')).toBeInTheDocument();
    expect(drawer.queryByRole('link', { name: /javascript/ })).not.toBeInTheDocument();
    expect(drawer.queryByRole('button', { name: /Restore/ })).not.toBeInTheDocument();

    await user.click(drawer.getByRole('button', { name: /Archive/ }));
    expect(archive).toHaveBeenCalledWith({ familyId: 'fam', id: 'k3', version: 4, restore: false });
  });

  it('offers Restore, not Edit, on an archived contact and says who archived it', async () => {
    const user = userEvent.setup();
    renderPage('/contacts?contact=k9');

    const drawer = within(await screen.findByRole('dialog', { name: 'Old maths tutor' }));
    expect(drawer.getByText(/Archived by Sam on 5 Nov 2026/)).toBeInTheDocument();
    expect(drawer.queryByRole('button', { name: /Edit/ })).not.toBeInTheDocument();

    await user.click(drawer.getByRole('button', { name: /Restore/ }));
    expect(archive).toHaveBeenCalledWith({ familyId: 'fam', id: 'k9', version: 4, restore: true });
  });

  it('edits at the version the parent saw, keeping every field it did not touch', async () => {
    const user = userEvent.setup();
    const full = contact({
      id: 'k2', kind: 'SCHOOL', childIds: ['c1'], name: 'Ms Okafor', role: 'Class teacher', organisation: 'Kilmorie Primary School',
      phones: [{ label: 'Office', value: '020 8690 1234' }, { label: null, value: '07700 900321' }],
      emails: [{ label: 'School', value: 'okafor@kilmorie.example.org' }],
      address: 'Kilmorie Road\nLondon SE23', website: 'https://kilmorie.example.org/', note: 'Year 4, Room 2',
    });
    current = [full];
    renderPage('/contacts?contact=k2');

    await user.click(within(await screen.findByRole('dialog', { name: 'Ms Okafor' })).getByRole('button', { name: /Edit/ }));
    const drawer = within(await screen.findByRole('dialog', { name: 'Edit contact' }));
    await user.clear(drawer.getByLabelText('Name'));
    await user.type(drawer.getByLabelText('Name'), 'Mrs Okafor');
    await user.click(drawer.getByRole('button', { name: 'Save contact' }));

    expect(update).toHaveBeenCalledWith({
      familyId: 'fam',
      id: 'k2',
      version: 4,
      details: {
        childIds: ['c1'], kind: 'SCHOOL', name: 'Mrs Okafor', organisation: 'Kilmorie Primary School', role: 'Class teacher',
        phones: [{ label: 'Office', value: '020 8690 1234' }, { label: null, value: '07700 900321' }],
        emails: [{ label: 'School', value: 'okafor@kilmorie.example.org' }],
        address: 'Kilmorie Road\nLondon SE23', website: 'https://kilmorie.example.org/', note: 'Year 4, Room 2',
      },
    });
  });

  it('shows the server message on a 409 and reloads the newest copy on request', async () => {
    const user = userEvent.setup();
    update.mockRejectedValue({
      response: { status: 409, data: { message: 'This contact has changed. Reload it and try again.' } },
    });
    refetch.mockResolvedValue({ data: { ...teacher, name: 'Ms Okafor-Smith', version: 5 } });
    renderPage('/contacts?contact=k2');

    await user.click(within(await screen.findByRole('dialog', { name: 'Ms Okafor' })).getByRole('button', { name: /Edit/ }));
    const drawer = within(await screen.findByRole('dialog', { name: 'Edit contact' }));
    await user.type(drawer.getByLabelText('Role (optional)'), ' (Year 4)');
    await user.click(drawer.getByRole('button', { name: 'Save contact' }));

    expect(await drawer.findByRole('alert')).toHaveTextContent('This contact has changed. Reload it and try again.');
    await user.click(drawer.getByRole('button', { name: /Reload/ }));

    expect(refetch).toHaveBeenCalled();
    expect(drawer.getByLabelText('Name')).toHaveValue('Ms Okafor-Smith');
    expect(drawer.queryByRole('alert')).not.toBeInTheDocument();

    update.mockClear();
    await user.click(drawer.getByRole('button', { name: 'Save contact' }));
    expect(update).toHaveBeenCalledWith(expect.objectContaining({ version: 5 }));
  });

  describe('for a family viewer', () => {
    beforeEach(() => {
      vi.mocked(apiHooks.useFamilies).mockReturnValue(query([familyWith(viewerMembership())]));
      vi.mocked(apiHooks.useCurrentParentId).mockReturnValue(undefined);
      // A skipped query answers nothing, and the calls the parent tests made are forgotten.
      vi.mocked(contactHooks.useContacts).mockClear();
      vi.mocked(contactHooks.useContacts).mockImplementation((familyId, archived) =>
        query(familyId ? (archived ? archivedList : current) : undefined),
      );
    });

    it('lists the contacts with nothing to add, and never asks for the archived ones', () => {
      renderPage();

      expect(screen.getByRole('region', { name: /School/ })).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: /Add contact/ })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: /Archived/ })).not.toBeInTheDocument();
      vi.mocked(contactHooks.useContacts).mock.calls
        .filter(([, archived]) => archived)
        .forEach(([familyId]) => expect(familyId).toBeUndefined());
    });

    it('opens a contact to read and call, without edit, archive or history', async () => {
      renderPage('/contacts?contact=k3');

      const drawer = within(await screen.findByRole('dialog', { name: 'Coach Dave' }));
      expect(drawer.getByRole('link', { name: 'Call +44 (0)7700 900-123' })).toBeInTheDocument();
      expect(drawer.queryByRole('button', { name: /Edit/ })).not.toBeInTheDocument();
      expect(drawer.queryByRole('button', { name: /Archive/ })).not.toBeInTheDocument();
      expect(drawer.queryByRole('heading', { name: 'History' })).not.toBeInTheDocument();
    });
  });
});
