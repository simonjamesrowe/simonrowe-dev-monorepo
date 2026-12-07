import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

import type { Child, Family, Invitation, Parent } from '../../lib/api/client';

import { FamilySetupHub } from './FamilySetupHub';

const family: Family = {
  id: 'fam-1',
  name: 'Rowe Family',
  timeZone: 'America/Los_Angeles',
  parentIds: [],
  childIds: [],
  invitationIds: [],
  createdAt: '2026-02-01T00:00:00Z',
};

const parent: Parent = {
  id: 'par-1',
  familyId: 'fam-1',
  fullName: 'Alex Rowe',
  email: 'alex@example.com',
  role: 'primary',
  status: 'active',
  auth0Id: 'auth0|1',
  color: '#0d9488',
  avatarUrl: undefined,
  lastSignedInAt: '2026-02-01T00:00:00Z',
};

const coParent: Parent = {
  ...parent,
  id: 'par-2',
  fullName: 'Jordan Rowe',
  email: 'jordan@example.com',
  role: 'co-parent',
  auth0Id: 'auth0|2',
};

const child: Child = {
  id: 'chi-1',
  familyId: 'fam-1',
  fullName: 'Theo Rowe',
  dateOfBirth: '2015-01-01',
  school: 'Test School',
  medicalNotes: 'None',
};

const invitation: Invitation = {
  id: 'inv-1',
  familyId: 'fam-1',
  email: 'sam@example.com',
  role: 'co-parent',
  status: 'pending',
  sentAt: '2026-02-01T00:00:00Z',
  expiresAt: '2026-02-08T00:00:00Z',
};

describe('FamilySetupHub child editor', () => {
  it('opens editor via childIdToEdit and saves updates', async () => {
    const user = userEvent.setup();
    const onUpdateChild = vi.fn();
    const onCloseChildEditor = vi.fn();

    render(
      <FamilySetupHub
        families={[family]}
        parents={[parent]}
        children={[child]}
        invitations={[] as Invitation[]}
        activeFamilyId="fam-1"
        childIdToEdit="chi-1"
        onCloseChildEditor={onCloseChildEditor}
        onUpdateChild={onUpdateChild}
      />,
    );

    const editor = within(screen.getByRole('dialog', { name: 'Theo Rowe' }));
    const dob = editor.getByLabelText('Date of birth');
    const fullName = editor.getByLabelText('Full name');
    const school = editor.getByLabelText('School (optional)');
    const medicalNotes = editor.getByLabelText('Medical notes (optional)');
    await user.clear(fullName);
    await user.type(fullName, 'Theo James Rowe');
    await user.clear(dob);
    await user.type(dob, '2014-12-31');
    await user.clear(school);
    await user.type(school, 'New School');
    await user.clear(medicalNotes);
    await user.type(medicalNotes, 'Updated notes');

    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(onUpdateChild).toHaveBeenCalledWith(
      'chi-1',
      expect.objectContaining({
        fullName: 'Theo James Rowe',
        dateOfBirth: '2014-12-31',
        school: 'New School',
        medicalNotes: 'Updated notes',
      }),
    );
    await user.click(screen.getByRole('button', { name: 'Close' }));
    expect(onCloseChildEditor).toHaveBeenCalledTimes(1);
  });

  it('clears a school and medical note that were emptied, rather than keeping them', async () => {
    const user = userEvent.setup();
    const onUpdateChild = vi.fn();
    render(
      <FamilySetupHub
        families={[family]}
        parents={[parent]}
        children={[child]}
        invitations={[] as Invitation[]}
        activeFamilyId="fam-1"
        childIdToEdit="chi-1"
        onUpdateChild={onUpdateChild}
      />,
    );

    const editor = within(screen.getByRole('dialog', { name: 'Theo Rowe' }));
    await user.clear(editor.getByLabelText('School (optional)'));
    await user.clear(editor.getByLabelText('Medical notes (optional)'));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    // An omitted field means "unchanged" to the API, so a clear has to be sent as ''.
    expect(onUpdateChild).toHaveBeenCalledWith(
      'chi-1',
      expect.objectContaining({ school: '', medicalNotes: '' }),
    );
  });

  it('manages family members and invitations', async () => {
    const user = userEvent.setup();
    const onUpdateFamily = vi.fn();
    const onAssignRole = vi.fn();
    const onAddChild = vi.fn();
    const onInviteCoParent = vi.fn();
    const onResendInvite = vi.fn();
    const onCancelInvite = vi.fn();

    const { container } = render(
      <FamilySetupHub
        families={[family]}
        parents={[parent, coParent]}
        children={[child]}
        invitations={[invitation]}
        activeFamilyId="fam-1"
        currentParentId="par-1"
        onUpdateFamily={onUpdateFamily}
        onAssignRole={onAssignRole}
        onAddChild={onAddChild}
        onInviteCoParent={onInviteCoParent}
        onResendInvite={onResendInvite}
        onCancelInvite={onCancelInvite}
      />,
    );

    await user.click(screen.getByRole('button', { name: 'Edit' }));

    // Only a primary parent may change a role, and never their own (the API refuses both).
    expect(screen.queryByRole('button', { name: /Make Alex Rowe/ })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Make Jordan Rowe a primary parent' }));

    await user.type(screen.getByPlaceholderText('First and last name'), 'Jamie Rowe');
    const dateInput = container.querySelector('input[type="date"]');
    expect(dateInput).not.toBeNull();
    await user.type(dateInput as HTMLInputElement, '2018-03-04');
    await user.type(screen.getByPlaceholderText('School name'), 'River School');
    await user.type(
      screen.getByPlaceholderText('Allergies, medications, or notes'),
      'Nut allergy',
    );
    await user.click(screen.getByRole('button', { name: 'Add child' }));

    await user.type(screen.getByLabelText('Their name (optional)'), '  Rhian ');
    await user.type(screen.getByPlaceholderText('coparent@example.com'), 'new@example.com');
    await user.selectOptions(screen.getByRole('combobox'), 'primary');
    await user.click(screen.getByRole('button', { name: 'Send invitation' }));

    const invitationCard = screen.getByText('sam@example.com').closest('div.rounded-xl');
    expect(invitationCard).not.toBeNull();
    await user.click(within(invitationCard as HTMLElement).getByRole('button', { name: 'Resend invitation' }));
    await user.click(within(invitationCard as HTMLElement).getByRole('button', { name: 'Cancel invitation' }));

    expect(onUpdateFamily).toHaveBeenCalledWith('fam-1', {});
    expect(onAssignRole).toHaveBeenCalledWith('par-2', 'primary');
    expect(onAddChild).toHaveBeenCalledWith({
      fullName: 'Jamie Rowe',
      dateOfBirth: '2018-03-04',
      school: 'River School',
      medicalNotes: 'Nut allergy',
    });
    expect(onInviteCoParent).toHaveBeenCalledWith('fam-1', 'new@example.com', 'primary', 'Rhian');
    expect(onResendInvite).toHaveBeenCalledWith('inv-1');
    expect(onCancelInvite).toHaveBeenCalledWith('inv-1');
    expect(container).toHaveTextContent('Rowe Family');

    const childCard = screen.getByText('Theo Rowe').closest('div.group');
    const editChildButton = childCard?.querySelector('button');
    expect(editChildButton).not.toBeNull();
    await user.click(editChildButton as HTMLButtonElement);
    const editor = screen.getByText('Edit child').closest('div.fixed');
    expect(editor).not.toBeNull();
    await user.click(within(editor as HTMLElement).getByRole('button', { name: 'Cancel' }));
  });
});

describe('FamilySetupHub school calendar link', () => {
  const linkToggle = "Suggest events from Term Time's school calendar";
  const classField = "Class (teacher's first name)";

  const renderEditor = (editing: Child) => {
    const onSaveSchoolCalendar = vi.fn();
    render(
      <FamilySetupHub
        families={[family]}
        parents={[parent]}
        children={[editing]}
        invitations={[] as Invitation[]}
        activeFamilyId="fam-1"
        childIdToEdit="chi-1"
        onUpdateChild={vi.fn()}
        onSaveSchoolCalendar={onSaveSchoolCalendar}
      />,
    );
    const editor = within(screen.getByRole('dialog', { name: 'Theo Rowe' }));
    return { onSaveSchoolCalendar, editor };
  };

  it('links a child with their class and the year from their date of birth', async () => {
    const user = userEvent.setup();
    const { onSaveSchoolCalendar, editor } = renderEditor(child);

    expect(editor.queryByLabelText(classField)).not.toBeInTheDocument();
    await user.click(editor.getByLabelText(linkToggle));
    await user.type(editor.getByLabelText(classField), 'Harriet ');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(onSaveSchoolCalendar).toHaveBeenCalledWith('chi-1', {
      classTeacher: 'Harriet',
      yearGroup: '',
    });
  });

  it('unlinks a linked child, and leaves an unchanged link alone', async () => {
    const user = userEvent.setup();
    const { onSaveSchoolCalendar, editor } = renderEditor({
      ...child,
      schoolCalendar: {
        classTeacher: 'Harriet',
        yearGroup: null,
        academicYear: '2026/27',
        currentYearGroup: 'Year 3',
        classIsCurrent: true,
      },
    });

    expect(
      editor.getByRole('option', { name: 'From date of birth (Year 3)' }),
    ).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(onSaveSchoolCalendar).not.toHaveBeenCalled();

    await user.click(editor.getByLabelText(linkToggle));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(onSaveSchoolCalendar).toHaveBeenCalledWith('chi-1', null);
  });

  it('asks about a class entered last school year, and saving confirms it', async () => {
    const user = userEvent.setup();
    const { onSaveSchoolCalendar, editor } = renderEditor({
      ...child,
      schoolCalendar: {
        classTeacher: 'Harriet',
        yearGroup: null,
        academicYear: '2025/26',
        currentYearGroup: 'Year 4',
        classIsCurrent: false,
      },
    });

    expect(editor.getByText(/This class was entered for 2025\/26/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(onSaveSchoolCalendar).toHaveBeenCalledWith('chi-1', {
      classTeacher: 'Harriet',
      yearGroup: '',
    });
  });
});

describe('FamilySetupHub copy invite link', () => {
  const link = {
    url: 'https://coparents.simonrowe.dev/invitations/accept#token=abc-123',
    email: 'sam@example.com',
    expiresAt: '2026-02-08T00:00:00Z',
  };

  const renderHub = (onGetInviteLink?: (id: string) => Promise<typeof link>) =>
    render(
      <FamilySetupHub
        families={[family]}
        parents={[parent]}
        children={[]}
        invitations={[invitation]}
        activeFamilyId="fam-1"
        onResendInvite={vi.fn()}
        onCancelInvite={vi.fn()}
        onGetInviteLink={onGetInviteLink}
      />,
    );

  it('copies the link with the one email address it works for, and says so', async () => {
    const user = userEvent.setup();
    const onGetInviteLink = vi.fn().mockResolvedValue(link);
    renderHub(onGetInviteLink);

    await user.click(screen.getByRole('button', { name: 'Copy invite link' }));

    expect(onGetInviteLink).toHaveBeenCalledWith('inv-1');
    const copied = await navigator.clipboard.readText();
    expect(copied).toContain(link.url);
    expect(copied).toContain('with sam@example.com');
    const status = await screen.findByRole('status');
    expect(status).toHaveTextContent('Invite link copied.');
    expect(within(status).getByText('sam@example.com')).toBeInTheDocument();
  });

  it('shows the message to copy by hand when the clipboard refuses', async () => {
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('NotAllowedError'));
    renderHub(vi.fn().mockResolvedValue(link));

    await user.click(screen.getByRole('button', { name: 'Copy invite link' }));

    const message = await screen.findByLabelText('Invitation message');
    expect((message as HTMLTextAreaElement).value).toContain(link.url);
    expect((message as HTMLTextAreaElement).value).toContain('sam@example.com');
    expect(screen.getByRole('status')).toHaveTextContent('Copy this message and send it');
  });

  it('reports a link that could not be fetched', async () => {
    const user = userEvent.setup();
    renderHub(
      vi.fn().mockRejectedValue({
        response: { data: { message: 'This invitation has expired. Resend it to get a new link' } },
      }),
    );

    await user.click(screen.getByRole('button', { name: 'Copy invite link' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('This invitation has expired');
  });

  it('offers no copy button without a way to fetch the link', () => {
    renderHub(undefined);
    expect(screen.getByRole('button', { name: 'Resend invitation' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Copy invite link' })).not.toBeInTheDocument();
  });
});

describe('FamilySetupHub sending an invitation to a new address', () => {
  const renderHub = (
    invite: Invitation,
    onChangeInviteEmail?: (id: string, email: string) => Promise<unknown>,
  ) =>
    render(
      <FamilySetupHub
        families={[family]}
        parents={[parent]}
        children={[]}
        invitations={[invite]}
        activeFamilyId="fam-1"
        onResendInvite={vi.fn()}
        onCancelInvite={vi.fn()}
        onGetInviteLink={vi.fn()}
        onChangeInviteEmail={onChangeInviteEmail}
      />,
    );

  it('sends an expired invitation to the new address and says where it went', async () => {
    const user = userEvent.setup();
    const onChangeInviteEmail = vi.fn().mockResolvedValue(undefined);
    renderHub({ ...invitation, status: 'expired' }, onChangeInviteEmail);

    // An expired invitation can be resent or redirected, but has no link and nothing to cancel.
    expect(screen.getByRole('button', { name: 'Resend invitation' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Copy invite link' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel invitation' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Change email' }));
    expect(screen.getByText(/The invitation to sam@example.com stops working/)).toBeInTheDocument();
    await user.type(screen.getByLabelText('New email address'), 'Sam.New@example.com');
    await user.click(screen.getByRole('button', { name: 'Send invitation' }));

    expect(onChangeInviteEmail).toHaveBeenCalledWith('inv-1', 'Sam.New@example.com');
    expect(await screen.findByRole('status')).toHaveTextContent(
      'A new invitation is on its way to sam.new@example.com.',
    );
    expect(screen.queryByLabelText('New email address')).not.toBeInTheDocument();
  });

  it('keeps the form open with the reason when the address is refused', async () => {
    const user = userEvent.setup();
    renderHub(
      invitation,
      vi.fn().mockRejectedValue({
        response: { data: { message: 'This email is already a member of this family' } },
      }),
    );

    await user.click(screen.getByRole('button', { name: 'Change email' }));
    await user.type(screen.getByLabelText('New email address'), 'alex@example.com');
    await user.click(screen.getByRole('button', { name: 'Send invitation' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('already a member');
    expect(screen.getByLabelText('New email address')).toBeInTheDocument();
  });

  it('offers a cancelled invitation only a new address, and nothing to a co-parent', () => {
    const { unmount } = renderHub({ ...invitation, status: 'canceled' }, vi.fn());
    expect(screen.getByRole('button', { name: 'Invite at a new address' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Resend invitation' })).not.toBeInTheDocument();
    unmount();

    render(
      <FamilySetupHub
        families={[family]}
        parents={[parent]}
        children={[]}
        invitations={[{ ...invitation, status: 'expired' }]}
        activeFamilyId="fam-1"
      />,
    );
    expect(screen.queryByRole('button', { name: 'Change email' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Resend invitation' })).not.toBeInTheDocument();
  });
});
