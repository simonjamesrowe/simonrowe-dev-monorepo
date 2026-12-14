import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { ToastProvider } from '../components/ui/ToastProvider';
import * as apiHooks from '../hooks/api';
import type { Child, FamilyMembership, FamilyViewer, Invitation, Parent } from '../lib/api/client';
import { coParentMembership, familyWith, viewerMembership } from '../test/memberships';

import SettingsPage from './SettingsPage';

vi.mock('../../analytics/analytics', () => ({ track: vi.fn() }));

vi.mock('../hooks/api', () => ({
  useFamilies: vi.fn(),
  useCurrentUser: vi.fn(),
  useCurrentParentId: vi.fn(),
  useUpdateCurrentUser: vi.fn(),
  useChildren: vi.fn(),
  useCreateChild: vi.fn(),
  useUpdateChild: vi.fn(),
  useSaveSchoolCalendar: vi.fn(),
  useParents: vi.fn(),
  useUpdateParentRole: vi.fn(),
  useUpdateFamily: vi.fn(),
  useChangeInvitationEmail: vi.fn(),
  useViewers: vi.fn(),
  useUpdateViewer: vi.fn(),
  useRemoveViewer: vi.fn(),
  useLeaveFamily: vi.fn(),
  useInvitationHistory: vi.fn(),
  useInvitations: vi.fn(),
  useRefreshInvitationHistory: vi.fn(),
  useCreateInvitation: vi.fn(),
  useResendInvitation: vi.fn(),
  useCancelInvitation: vi.fn(),
  fetchInvitationLink: vi.fn(),
}));

const query = <T,>(data: T) => ({ data, isLoading: false, isError: false }) as never;
const mutation = (mutateAsync = vi.fn().mockResolvedValue({})) => ({ mutateAsync, isPending: false }) as never;

const grandma: FamilyViewer = {
  id: 'v1',
  familyId: 'fam',
  fullName: 'Jean Rowe',
  email: 'jean@example.com',
  relationship: 'Grandma',
  status: 'active',
  grants: { medicalNotes: false, sharedDocuments: false },
  createdAt: '2026-11-01T10:00:00Z',
  acceptedAt: '2026-11-02T10:00:00Z',
};

const sitter: FamilyViewer = {
  ...grandma,
  id: 'v2',
  fullName: 'Pat Sitter',
  email: 'Pat@example.com',
  relationship: null,
  status: 'invited',
  acceptedAt: null,
};

const sitterInvite: Invitation = {
  id: 'inv-pat',
  familyId: 'fam',
  email: 'pat@example.com',
  role: 'viewer',
  status: 'pending',
  sentAt: '2026-12-01T10:00:00Z',
  expiresAt: '2026-12-15T10:00:00Z',
};

const coParentInvite: Invitation = {
  id: 'inv-cp',
  familyId: 'fam',
  email: 'new@example.com',
  role: 'co-parent',
  status: 'pending',
  sentAt: '2026-12-01T10:00:00Z',
  expiresAt: '2026-12-08T10:00:00Z',
};

const alex: Parent = {
  id: 'par-1',
  familyId: 'fam',
  fullName: 'Alex Rowe',
  email: 'alex@example.com',
  role: 'primary',
  status: 'active',
  auth0Id: 'auth0|1',
  color: '#0d9488',
  avatarUrl: undefined,
  lastSignedInAt: '2026-02-01T00:00:00Z',
};

const jordan: Parent = { ...alex, id: 'par-2', fullName: 'Jordan Rowe', email: 'jordan@example.com', role: 'co-parent' };

const mia: Child = { id: 'chi-1', familyId: 'fam', fullName: 'Mia Rowe', dateOfBirth: '2018-05-01' };
const leo: Child = { id: 'chi-2', familyId: 'fam', fullName: 'Leo Rowe', dateOfBirth: '2020-07-01' };

/** The primary parent: a co-parent's permissions plus managing parents and inviting a co-parent. */
const primaryMembership = (): FamilyMembership => ({
  ...coParentMembership(),
  role: 'primary',
  permissions: [...coParentMembership().permissions, 'PARENTS_MANAGE', 'COPARENT_INVITE'],
});

const signedInAs = (profileId?: string) =>
  query({
    auth0Id: 'auth0|1',
    email: 'alex@example.com',
    isNewUser: false,
    profiles: profileId ? [{ id: profileId, familyId: 'fam', fullName: 'Alex Rowe', role: 'co-parent', status: 'active' }] : [],
  });

const create = vi.fn().mockResolvedValue({ id: 'inv-new', familyId: 'fam', role: 'viewer' });
const update = vi.fn().mockResolvedValue({});
const remove = vi.fn().mockResolvedValue(undefined);
const leave = vi.fn().mockResolvedValue(undefined);
const resend = vi.fn().mockResolvedValue({});
const cancel = vi.fn().mockResolvedValue({});
const updateFamily = vi.fn().mockResolvedValue({});
const updateMe = vi.fn().mockResolvedValue({});

const renderPage = (path = '/settings') =>
  render(
    <ToastProvider>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/settings/*" element={<SettingsPage />} />
          <Route path="/" element={<p>Home</p>} />
        </Routes>
      </MemoryRouter>
    </ToastProvider>,
  );

describe('SettingsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(apiHooks.useFamilies).mockReturnValue(query([familyWith(coParentMembership())]));
    vi.mocked(apiHooks.useViewers).mockReturnValue(query([grandma, sitter]));
    vi.mocked(apiHooks.useInvitations).mockReturnValue(query([sitterInvite]));
    vi.mocked(apiHooks.useCreateInvitation).mockReturnValue(mutation(create));
    vi.mocked(apiHooks.useUpdateViewer).mockReturnValue(mutation(update));
    vi.mocked(apiHooks.useRemoveViewer).mockReturnValue(mutation(remove));
    vi.mocked(apiHooks.useLeaveFamily).mockReturnValue(mutation(leave));
    vi.mocked(apiHooks.useResendInvitation).mockReturnValue(mutation(resend));
    vi.mocked(apiHooks.useInvitationHistory).mockReturnValue({ data: undefined, isLoading: true } as never);
    vi.mocked(apiHooks.useRefreshInvitationHistory).mockReturnValue(vi.fn());
    vi.mocked(apiHooks.useCancelInvitation).mockReturnValue(mutation(cancel));
    vi.mocked(apiHooks.useCurrentUser).mockReturnValue(signedInAs('par-1'));
    vi.mocked(apiHooks.useCurrentParentId).mockReturnValue('par-1');
    vi.mocked(apiHooks.useUpdateCurrentUser).mockReturnValue(mutation(updateMe));
    vi.mocked(apiHooks.useChildren).mockReturnValue(query([mia, leo]));
    vi.mocked(apiHooks.useCreateChild).mockReturnValue(mutation());
    vi.mocked(apiHooks.useUpdateChild).mockReturnValue(mutation());
    vi.mocked(apiHooks.useSaveSchoolCalendar).mockReturnValue(mutation());
    vi.mocked(apiHooks.useParents).mockReturnValue(query([alex, jordan]));
    vi.mocked(apiHooks.useUpdateParentRole).mockReturnValue(mutation());
    vi.mocked(apiHooks.useUpdateFamily).mockReturnValue(mutation(updateFamily));
    vi.mocked(apiHooks.useChangeInvitationEmail).mockReturnValue(mutation());
  });

  describe('the section list', () => {
    it('lists the sections a co-parent may open, each with what it holds', () => {
      renderPage();

      const nav = within(screen.getByRole('navigation', { name: 'Settings sections' }));
      expect(nav.getByRole('link', { name: /^Family Rowe · London/ })).toHaveAttribute('href', '/settings/family');
      expect(nav.getByRole('link', { name: /^Children Mia and Leo/ })).toHaveAttribute('href', '/settings/children');
      expect(nav.getByRole('link', { name: /^People 2 parents · 2 viewers · 1 invited/ })).toHaveAttribute(
        'href',
        '/settings/people',
      );
      expect(nav.getByRole('img', { name: 'Something is waiting' })).toBeInTheDocument();
      expect(nav.getByRole('link', { name: /^Your profile Alex Rowe/ })).toHaveAttribute('href', '/settings/profile');
      expect(nav.queryByRole('link', { name: /Leave this family/ })).not.toBeInTheDocument();
      // On a phone /settings is the list itself: no section is open beside it.
      expect(screen.queryByRole('heading', { level: 2 })).not.toBeInTheDocument();
    });

    it('opens the first section beside the list on a wide screen', () => {
      const matchMedia = vi.fn().mockReturnValue({ matches: true, addEventListener: vi.fn(), removeEventListener: vi.fn() });
      vi.stubGlobal('matchMedia', matchMedia);
      try {
        renderPage();
        expect(screen.getByRole('heading', { level: 2, name: 'Family' })).toBeInTheDocument();
        expect(matchMedia).toHaveBeenCalledWith('(min-width: 1024px)');
      } finally {
        vi.unstubAllGlobals();
      }
    });

    it('sends a link to an unknown section back to the list', () => {
      renderPage('/settings/billing');
      expect(screen.getByRole('navigation', { name: 'Settings sections' })).toBeInTheDocument();
      expect(screen.queryByRole('heading', { level: 2 })).not.toBeInTheDocument();
    });

    it('waits for the signed-in user before deciding there is no profile', () => {
      vi.mocked(apiHooks.useCurrentUser).mockReturnValue({ data: undefined, isLoading: true } as never);
      renderPage('/settings/profile');
      expect(screen.getByText('Loading…')).toBeInTheDocument();
    });
  });

  describe('family details', () => {
    it('renames the family, sending only the name', async () => {
      const user = userEvent.setup();
      renderPage('/settings/family');

      await user.click(screen.getByRole('button', { name: 'Edit' }));
      const name = screen.getByLabelText('Family name');
      await user.clear(name);
      await user.type(name, 'The Rowes');
      await user.click(screen.getByRole('button', { name: 'Save changes' }));

      expect(updateFamily).toHaveBeenCalledWith({ id: 'fam', name: 'The Rowes' });
      expect(await screen.findByText('Saved')).toBeInTheDocument();
    });
  });

  describe('your profile', () => {
    it("renames the signed-in parent, never anyone else", async () => {
      const user = userEvent.setup();
      renderPage('/settings/profile');

      expect(screen.getByText('alex@example.com')).toBeInTheDocument();
      await user.click(screen.getByRole('button', { name: 'Edit' }));
      await user.type(screen.getByLabelText('Name'), ' J');
      await user.click(screen.getByRole('button', { name: 'Save changes' }));

      expect(updateMe).toHaveBeenCalledWith({ fullName: 'Alex Rowe J' });
    });
  });

  describe('people', () => {
    it('shows a co-parent the invitations but nothing to act on them', () => {
      vi.mocked(apiHooks.useInvitations).mockReturnValue(query([sitterInvite, coParentInvite]));
      vi.mocked(apiHooks.useCurrentUser).mockReturnValue(signedInAs('par-2'));
      vi.mocked(apiHooks.useCurrentParentId).mockReturnValue('par-2');
      renderPage('/settings/people');

      expect(screen.getByRole('heading', { name: 'Co-parent invitations' })).toBeInTheDocument();
      expect(screen.queryByRole('form', { name: 'Invite a co-parent' })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: /^Make / })).not.toBeInTheDocument();
      // The history is the primary parent's: a co-parent never asks for it.
      expect(screen.getByText('new@example.com')).toBeInTheDocument();
      expect(apiHooks.useInvitationHistory).not.toHaveBeenCalled();
    });

    it('lets the primary parent invite a co-parent and change a role', async () => {
      const user = userEvent.setup();
      vi.mocked(apiHooks.useFamilies).mockReturnValue(query([familyWith(primaryMembership())]));
      vi.mocked(apiHooks.useInvitations).mockReturnValue(query([sitterInvite, coParentInvite]));
      renderPage('/settings/people');

      expect(screen.getByText('Loading invitation history…')).toBeInTheDocument();
      expect(apiHooks.useInvitationHistory).toHaveBeenCalledWith('inv-cp');
      const form = within(screen.getByRole('form', { name: 'Invite a co-parent' }));
      await user.type(form.getByLabelText('Email'), 'rhian@example.com');
      await user.click(form.getByRole('button', { name: 'Send invitation' }));

      expect(create).toHaveBeenCalledWith({
        familyId: 'fam',
        email: 'rhian@example.com',
        role: 'co-parent',
        name: undefined,
      });
      expect(screen.getByRole('button', { name: 'Make Jordan Rowe a primary parent' })).toBeInTheDocument();
    });
  });

  describe('for a parent', () => {
    it('invites a viewer with a relationship and only the grants ticked, both off by default', async () => {
      const user = userEvent.setup();
      renderPage('/settings/people');

      const form = screen.getByRole('form', { name: 'Invite a family viewer' });
      expect(within(form).getByRole('checkbox', { name: /Medical notes/ })).not.toBeChecked();
      expect(within(form).getByRole('checkbox', { name: /Shared documents/ })).not.toBeChecked();

      await user.type(within(form).getByLabelText('Email'), 'nan@example.com');
      await user.type(within(form).getByLabelText('Their name (optional)'), 'Nan');
      await user.type(within(form).getByLabelText('Relationship (optional)'), 'Grandma');
      await user.click(within(form).getByRole('checkbox', { name: /Medical notes/ }));
      await user.click(within(form).getByRole('button', { name: 'Send invitation' }));

      expect(create).toHaveBeenCalledWith({
        familyId: 'fam',
        email: 'nan@example.com',
        role: 'viewer',
        name: 'Nan',
        relationship: 'Grandma',
        grants: { medicalNotes: true, sharedDocuments: false },
      });
    });

    it('lists viewers and saves a changed grant with the relationship', async () => {
      const user = userEvent.setup();
      renderPage('/settings/people');

      const list = screen.getByRole('list', { name: 'Family viewers' });
      const jean = within(list).getByText('Jean Rowe').closest('li') as HTMLElement;
      expect(jean).toHaveTextContent('Can view');
      expect(within(jean).getByRole('button', { name: 'Save changes' })).toBeDisabled();

      await user.click(within(jean).getByRole('checkbox', { name: /Shared documents/ }));
      await user.click(within(jean).getByRole('button', { name: 'Save changes' }));

      expect(update).toHaveBeenCalledWith({
        familyId: 'fam',
        viewerId: 'v1',
        relationship: 'Grandma',
        grants: { medicalNotes: false, sharedDocuments: true },
      });
    });

    it('removes a viewer only after a second press', async () => {
      const user = userEvent.setup();
      renderPage('/settings/people');

      const jean = screen.getByText('Jean Rowe').closest('li') as HTMLElement;
      await user.click(within(jean).getByRole('button', { name: 'Remove' }));
      expect(remove).not.toHaveBeenCalled();
      await user.click(within(jean).getByRole('button', { name: 'Remove Jean Rowe?' }));

      expect(remove).toHaveBeenCalledWith({ familyId: 'fam', viewerId: 'v1' });
    });

    it("manages an invited viewer's pending invitation", async () => {
      const user = userEvent.setup();
      renderPage('/settings/people');

      const pat = screen.getByText('Pat Sitter').closest('li') as HTMLElement;
      expect(pat).toHaveTextContent('Invited');
      expect(within(pat).queryByRole('button', { name: 'Remove' })).not.toBeInTheDocument();
      expect(within(pat).getByRole('button', { name: 'Copy invite link' })).toBeInTheDocument();
      await user.click(within(pat).getByRole('button', { name: 'Resend invitation' }));
      await user.click(within(pat).getByRole('button', { name: 'Cancel invitation' }));

      expect(resend).toHaveBeenCalledWith({ id: 'inv-pat', familyId: 'fam' });
      expect(cancel).toHaveBeenCalledWith({ id: 'inv-pat', familyId: 'fam' });
    });

    it('offers no way to leave the family, even from an old link', () => {
      renderPage('/settings/leave');
      expect(screen.queryByRole('button', { name: 'Leave this family' })).not.toBeInTheDocument();
      expect(screen.getByRole('navigation', { name: 'Settings sections' })).toBeInTheDocument();
    });
  });

  describe('for a family viewer', () => {
    beforeEach(() => {
      vi.mocked(apiHooks.useFamilies).mockReturnValue(query([familyWith(viewerMembership(), { name: 'The Rowes' })]));
    });

    beforeEach(() => {
      vi.mocked(apiHooks.useCurrentUser).mockReturnValue(signedInAs(undefined));
      vi.mocked(apiHooks.useCurrentParentId).mockReturnValue(undefined);
    });

    it('lists only leaving, and never asks for viewers, invitations, parents or children', () => {
      renderPage();

      expect(screen.getByText(/You can view this family's calendar and contacts\./)).toBeInTheDocument();
      const nav = within(screen.getByRole('navigation', { name: 'Settings sections' }));
      expect(nav.getAllByRole('link')).toHaveLength(1);
      expect(nav.getByRole('link', { name: /Leave this family/ })).toHaveAttribute('href', '/settings/leave');
      for (const hook of [apiHooks.useViewers, apiHooks.useInvitations, apiHooks.useParents, apiHooks.useChildren]) {
        expect(hook).not.toHaveBeenCalledWith('fam');
      }
    });

    it('cannot open a parent section from an old link', () => {
      renderPage('/settings/children');
      expect(screen.queryByRole('heading', { name: 'Children' })).not.toBeInTheDocument();
      expect(screen.queryByText('Mia Rowe')).not.toBeInTheDocument();
    });

    it('says what the grants add to what they can see', () => {
      vi.mocked(apiHooks.useFamilies).mockReturnValue(
        query([familyWith(viewerMembership({ medicalNotes: true, sharedDocuments: true }), { name: 'The Rowes' })]),
      );

      renderPage('/settings/leave');

      expect(
        screen.getAllByText(
          /calendar, contacts, the children's medical notes and documents the parents share with you\./,
        )[0],
      ).toBeInTheDocument();
    });

    it('leaves after confirming, and goes home', async () => {
      const user = userEvent.setup();
      renderPage('/settings/leave');

      await user.click(screen.getByRole('button', { name: 'Leave this family' }));
      expect(leave).not.toHaveBeenCalled();
      await user.click(screen.getByRole('button', { name: 'Yes, leave The Rowes' }));

      expect(leave).toHaveBeenCalledWith({ familyId: 'fam' });
      expect(await screen.findByText('Home')).toBeInTheDocument();
    });
  });
});
