import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { ToastProvider } from '../components/ui/ToastProvider';
import * as apiHooks from '../hooks/api';
import type { FamilyViewer, Invitation } from '../lib/api/client';
import { coParentMembership, familyWith, viewerMembership } from '../test/memberships';

import SettingsPage from './SettingsPage';

vi.mock('../../analytics/analytics', () => ({ track: vi.fn() }));

vi.mock('../hooks/api', () => ({
  useFamilies: vi.fn(),
  useViewers: vi.fn(),
  useUpdateViewer: vi.fn(),
  useRemoveViewer: vi.fn(),
  useLeaveFamily: vi.fn(),
  useInvitations: vi.fn(),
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

const create = vi.fn().mockResolvedValue({ id: 'inv-new', familyId: 'fam', role: 'viewer' });
const update = vi.fn().mockResolvedValue({});
const remove = vi.fn().mockResolvedValue(undefined);
const leave = vi.fn().mockResolvedValue(undefined);
const resend = vi.fn().mockResolvedValue({});
const cancel = vi.fn().mockResolvedValue({});

const renderPage = () =>
  render(
    <ToastProvider>
      <MemoryRouter initialEntries={['/settings']}>
        <Routes>
          <Route path="/settings" element={<SettingsPage />} />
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
    vi.mocked(apiHooks.useCancelInvitation).mockReturnValue(mutation(cancel));
  });

  describe('for a parent', () => {
    it('invites a viewer with a relationship and only the grants ticked, both off by default', async () => {
      const user = userEvent.setup();
      renderPage();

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
      renderPage();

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
      renderPage();

      const jean = screen.getByText('Jean Rowe').closest('li') as HTMLElement;
      await user.click(within(jean).getByRole('button', { name: 'Remove' }));
      expect(remove).not.toHaveBeenCalled();
      await user.click(within(jean).getByRole('button', { name: 'Remove Jean Rowe?' }));

      expect(remove).toHaveBeenCalledWith({ familyId: 'fam', viewerId: 'v1' });
    });

    it("manages an invited viewer's pending invitation", async () => {
      const user = userEvent.setup();
      renderPage();

      const pat = screen.getByText('Pat Sitter').closest('li') as HTMLElement;
      expect(pat).toHaveTextContent('Invited');
      expect(within(pat).queryByRole('button', { name: 'Remove' })).not.toBeInTheDocument();
      expect(within(pat).getByRole('button', { name: 'Copy invite link' })).toBeInTheDocument();
      await user.click(within(pat).getByRole('button', { name: 'Resend invitation' }));
      await user.click(within(pat).getByRole('button', { name: 'Cancel invitation' }));

      expect(resend).toHaveBeenCalledWith({ id: 'inv-pat', familyId: 'fam' });
      expect(cancel).toHaveBeenCalledWith({ id: 'inv-pat', familyId: 'fam' });
    });

    it('offers no way to leave the family', () => {
      renderPage();
      expect(screen.queryByRole('button', { name: 'Leave this family' })).not.toBeInTheDocument();
    });
  });

  describe('for a family viewer', () => {
    beforeEach(() => {
      vi.mocked(apiHooks.useFamilies).mockReturnValue(query([familyWith(viewerMembership(), { name: 'The Rowes' })]));
    });

    it('shows only leaving, and never asks for viewers or invitations', () => {
      renderPage();

      expect(screen.getByText(/You can view this family's calendar and contacts\./)).toBeInTheDocument();

      expect(screen.queryByRole('heading', { name: 'Family viewers' })).not.toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Leave this family' })).toBeInTheDocument();
      expect(apiHooks.useViewers).not.toHaveBeenCalled();
      expect(apiHooks.useInvitations).not.toHaveBeenCalled();
    });

    it('says what the grants add to what they can see', () => {
      vi.mocked(apiHooks.useFamilies).mockReturnValue(
        query([familyWith(viewerMembership({ medicalNotes: true, sharedDocuments: true }), { name: 'The Rowes' })]),
      );

      renderPage();

      expect(
        screen.getByText(
          /calendar, contacts, the children's medical notes and documents the parents share with you\./,
        ),
      ).toBeInTheDocument();
    });

    it('leaves after confirming, and goes home', async () => {
      const user = userEvent.setup();
      renderPage();

      await user.click(screen.getByRole('button', { name: 'Leave this family' }));
      expect(leave).not.toHaveBeenCalled();
      await user.click(screen.getByRole('button', { name: 'Yes, leave The Rowes' }));

      expect(leave).toHaveBeenCalledWith({ familyId: 'fam' });
      expect(await screen.findByText('Home')).toBeInTheDocument();
    });
  });
});
