import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

import type { Invitation, InvitationLink } from '../../lib/api/client';

import { CoParentInvitations } from './CoParentInvitations';

const invitation: Invitation = {
  id: 'inv-1',
  familyId: 'fam-1',
  email: 'sam@example.com',
  role: 'co-parent',
  status: 'pending',
  sentAt: '2026-02-01T00:00:00Z',
  expiresAt: '2026-02-08T00:00:00Z',
};

describe('CoParentInvitations sending one', () => {
  it('sends the trimmed name with the address and role, then clears the form', async () => {
    const user = userEvent.setup();
    const onInvite = vi.fn().mockResolvedValue(undefined);
    render(<CoParentInvitations familyId="fam-1" invitations={[]} onInvite={onInvite} />);

    await user.type(screen.getByLabelText('Their name (optional)'), '  Rhian ');
    await user.type(screen.getByLabelText('Email'), 'new@example.com');
    await user.selectOptions(screen.getByLabelText('Role'), 'primary');
    await user.click(screen.getByRole('button', { name: 'Send invitation' }));

    expect(onInvite).toHaveBeenCalledWith('fam-1', 'new@example.com', 'primary', 'Rhian');
    expect(screen.getByLabelText('Email')).toHaveValue('');
  });

  it('keeps the address, with the reason, when the invitation is refused', async () => {
    const user = userEvent.setup();
    render(
      <CoParentInvitations
        familyId="fam-1"
        invitations={[]}
        onInvite={vi.fn().mockRejectedValue({ response: { data: { message: 'Already invited' } } })}
      />,
    );

    await user.type(screen.getByLabelText('Email'), 'new@example.com');
    await user.click(screen.getByRole('button', { name: 'Send invitation' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Already invited');
    expect(screen.getByLabelText('Email')).toHaveValue('new@example.com');
  });

  it('shows no form without a way to invite', () => {
    render(<CoParentInvitations familyId="fam-1" invitations={[invitation]} />);
    expect(screen.queryByRole('form', { name: 'Invite a co-parent' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Resend invitation' })).not.toBeInTheDocument();
  });
});

describe('CoParentInvitations a pending invitation', () => {
  it('resends and cancels it', async () => {
    const user = userEvent.setup();
    const onResend = vi.fn();
    const onCancel = vi.fn();
    render(<CoParentInvitations familyId="fam-1" invitations={[invitation]} onResend={onResend} onCancel={onCancel} />);

    const row = within(screen.getByText('sam@example.com').closest('li') as HTMLElement);
    expect(row.getByText('Pending')).toBeInTheDocument();
    await user.click(row.getByRole('button', { name: 'Resend invitation' }));
    await user.click(row.getByRole('button', { name: 'Cancel invitation' }));

    expect(onResend).toHaveBeenCalledWith('inv-1');
    expect(onCancel).toHaveBeenCalledWith('inv-1');
  });
});

describe('CoParentInvitations copy invite link', () => {
  const link: InvitationLink = {
    url: 'https://coparents.simonrowe.dev/invitations/accept#token=abc-123',
    email: 'sam@example.com',
    expiresAt: '2026-02-08T00:00:00Z',
  };

  const renderList = (onGetLink?: (id: string) => Promise<InvitationLink>) =>
    render(
      <CoParentInvitations
        familyId="fam-1"
        invitations={[invitation]}
        onResend={vi.fn()}
        onCancel={vi.fn()}
        onGetLink={onGetLink}
      />,
    );

  it('copies the link with the one email address it works for, and says so', async () => {
    const user = userEvent.setup();
    const onGetLink = vi.fn().mockResolvedValue(link);
    renderList(onGetLink);

    await user.click(screen.getByRole('button', { name: 'Copy invite link' }));

    expect(onGetLink).toHaveBeenCalledWith('inv-1');
    const copied = await navigator.clipboard.readText();
    expect(copied).toContain(link.url);
    expect(copied).toContain('with sam@example.com');
    const status = await screen.findByRole('status');
    expect(status).toHaveTextContent('Invite link copied.');
  });

  it('shows the message to copy by hand when the clipboard refuses', async () => {
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('NotAllowedError'));
    renderList(vi.fn().mockResolvedValue(link));

    await user.click(screen.getByRole('button', { name: 'Copy invite link' }));

    const message = await screen.findByLabelText('Invitation message');
    expect((message as HTMLTextAreaElement).value).toContain(link.url);
    expect(screen.getByRole('status')).toHaveTextContent('Copy this message and send it');
  });

  it('reports a link that could not be fetched', async () => {
    const user = userEvent.setup();
    renderList(
      vi.fn().mockRejectedValue({
        response: { data: { message: 'This invitation has expired. Resend it to get a new link' } },
      }),
    );

    await user.click(screen.getByRole('button', { name: 'Copy invite link' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('This invitation has expired');
  });

  it('offers no copy button without a way to fetch the link', () => {
    renderList(undefined);
    expect(screen.getByRole('button', { name: 'Resend invitation' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Copy invite link' })).not.toBeInTheDocument();
  });
});

describe('CoParentInvitations sending an invitation to a new address', () => {
  const renderList = (invite: Invitation, onChangeEmail?: (id: string, email: string) => Promise<unknown>) =>
    render(
      <CoParentInvitations
        familyId="fam-1"
        invitations={[invite]}
        onResend={vi.fn()}
        onCancel={vi.fn()}
        onGetLink={vi.fn()}
        onChangeEmail={onChangeEmail}
      />,
    );

  it('sends an expired invitation to the new address and says where it went', async () => {
    const user = userEvent.setup();
    const onChangeEmail = vi.fn().mockResolvedValue(undefined);
    renderList({ ...invitation, status: 'expired' }, onChangeEmail);

    // An expired invitation can be resent or redirected, but has no link and nothing to cancel.
    expect(screen.getByRole('button', { name: 'Resend invitation' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Copy invite link' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel invitation' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Change email' }));
    expect(screen.getByText(/The invitation to sam@example.com stops working/)).toBeInTheDocument();
    await user.type(screen.getByLabelText('New email address'), 'Sam.New@example.com');
    await user.click(screen.getByRole('button', { name: 'Send invitation' }));

    expect(onChangeEmail).toHaveBeenCalledWith('inv-1', 'Sam.New@example.com');
    expect(await screen.findByRole('status')).toHaveTextContent(
      'A new invitation is on its way to sam.new@example.com.',
    );
    expect(screen.queryByLabelText('New email address')).not.toBeInTheDocument();
  });

  it('keeps the form open with the reason when the address is refused', async () => {
    const user = userEvent.setup();
    renderList(
      invitation,
      vi.fn().mockRejectedValue({ response: { data: { message: 'This email is already a member of this family' } } }),
    );

    await user.click(screen.getByRole('button', { name: 'Change email' }));
    await user.type(screen.getByLabelText('New email address'), 'alex@example.com');
    await user.click(screen.getByRole('button', { name: 'Send invitation' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('already a member');
    expect(screen.getByLabelText('New email address')).toBeInTheDocument();
  });

  it('offers a cancelled invitation only a new address', () => {
    renderList({ ...invitation, status: 'canceled' }, vi.fn());
    expect(screen.getByText('Cancelled')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Invite at a new address' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Resend invitation' })).not.toBeInTheDocument();
  });
});
