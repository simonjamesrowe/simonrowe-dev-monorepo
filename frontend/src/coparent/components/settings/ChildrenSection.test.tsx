import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

import type { Child } from '../../lib/api/client';

import { ChildrenSection } from './ChildrenSection';

const child: Child = {
  id: 'chi-1',
  familyId: 'fam-1',
  fullName: 'Theo Rowe',
  dateOfBirth: '2015-01-01',
  school: 'Test School',
  medicalNotes: 'None',
};

describe('ChildrenSection child editor', () => {
  it('opens via childIdToEdit, saves the changes and then closes', async () => {
    const user = userEvent.setup();
    const onUpdateChild = vi.fn().mockResolvedValue({});
    const onCloseChildEditor = vi.fn();

    render(
      <ChildrenSection
        children={[child]}
        childIdToEdit="chi-1"
        onCloseChildEditor={onCloseChildEditor}
        onUpdateChild={onUpdateChild}
      />,
    );

    const editor = within(screen.getByRole('dialog', { name: 'Theo Rowe' }));
    const fullName = editor.getByLabelText('Full name');
    const dob = editor.getByLabelText('Date of birth');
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

    await user.click(editor.getByRole('button', { name: 'Save changes' }));

    expect(onUpdateChild).toHaveBeenCalledWith(
      'chi-1',
      expect.objectContaining({
        fullName: 'Theo James Rowe',
        dateOfBirth: '2014-12-31',
        school: 'New School',
        medicalNotes: 'Updated notes',
      }),
    );
    expect(onCloseChildEditor).toHaveBeenCalledTimes(1);
  });

  it('stays open with the reason when the save is refused', async () => {
    const user = userEvent.setup();
    const onCloseChildEditor = vi.fn();
    render(
      <ChildrenSection
        children={[child]}
        childIdToEdit="chi-1"
        onCloseChildEditor={onCloseChildEditor}
        onUpdateChild={vi.fn().mockRejectedValue({ response: { data: { message: 'Date of birth is in the future' } } })}
      />,
    );

    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Date of birth is in the future');
    expect(screen.getByRole('dialog', { name: 'Theo Rowe' })).toBeInTheDocument();
    expect(onCloseChildEditor).not.toHaveBeenCalled();
  });

  it('says the details were kept when only the school calendar link fails', async () => {
    const user = userEvent.setup();
    const onCloseChildEditor = vi.fn();
    render(
      <ChildrenSection
        children={[child]}
        childIdToEdit="chi-1"
        onCloseChildEditor={onCloseChildEditor}
        onUpdateChild={vi.fn().mockResolvedValue({})}
        onSaveSchoolCalendar={vi.fn().mockRejectedValue({ response: { data: { message: 'Class is too long' } } })}
      />,
    );

    const editor = within(screen.getByRole('dialog', { name: 'Theo Rowe' }));
    await user.click(editor.getByLabelText("Suggest events from Term Time's school calendar"));
    await user.type(editor.getByLabelText("Class (teacher's first name)"), 'Harriet');
    await user.click(editor.getByRole('button', { name: 'Save changes' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent("Theo Rowe's details were saved, but not the school calendar link.");
    expect(alert).toHaveTextContent('Class is too long');
    expect(onCloseChildEditor).not.toHaveBeenCalled();
  });

  it('clears a school and medical note that were emptied, rather than keeping them', async () => {
    const user = userEvent.setup();
    const onUpdateChild = vi.fn().mockResolvedValue({});
    render(<ChildrenSection children={[child]} childIdToEdit="chi-1" onUpdateChild={onUpdateChild} />);

    const editor = within(screen.getByRole('dialog', { name: 'Theo Rowe' }));
    await user.clear(editor.getByLabelText('School (optional)'));
    await user.clear(editor.getByLabelText('Medical notes (optional)'));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    // An omitted field means "unchanged" to the API, so a clear has to be sent as ''.
    expect(onUpdateChild).toHaveBeenCalledWith('chi-1', expect.objectContaining({ school: '', medicalNotes: '' }));
  });

  it("opens from the child's Edit button and cancels without saving", async () => {
    const user = userEvent.setup();
    const onUpdateChild = vi.fn();
    render(<ChildrenSection children={[child]} onUpdateChild={onUpdateChild} />);

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Edit Theo Rowe' }));
    const editor = within(screen.getByRole('dialog', { name: 'Theo Rowe' }));
    await user.click(editor.getByRole('button', { name: 'Cancel' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(onUpdateChild).not.toHaveBeenCalled();
  });
});

describe('ChildrenSection adding a child', () => {
  const fillIn = async (user: ReturnType<typeof userEvent.setup>) => {
    await user.type(screen.getByLabelText('Full name'), 'Jamie Rowe');
    await user.type(screen.getByLabelText('Date of birth'), '2018-03-04');
    await user.type(screen.getByLabelText('School (optional)'), 'River School');
    await user.type(screen.getByLabelText('Medical notes (optional)'), 'Nut allergy');
  };

  it('opens the form straight away when there are no children yet', async () => {
    const user = userEvent.setup();
    const onAddChild = vi.fn().mockResolvedValue({});
    render(<ChildrenSection children={[]} onAddChild={onAddChild} />);

    await fillIn(user);
    await user.click(screen.getByRole('button', { name: 'Add child' }));

    expect(onAddChild).toHaveBeenCalledWith({
      fullName: 'Jamie Rowe',
      dateOfBirth: '2018-03-04',
      school: 'River School',
      medicalNotes: 'Nut allergy',
    });
  });

  it('keeps the form behind "Add a child" once there are children, and closes it after adding', async () => {
    const user = userEvent.setup();
    const onAddChild = vi.fn().mockResolvedValue({});
    render(<ChildrenSection children={[child]} onAddChild={onAddChild} onUpdateChild={vi.fn()} />);

    expect(screen.queryByRole('form', { name: 'Add a child' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add a child' }));
    await fillIn(user);
    await user.click(screen.getByRole('button', { name: 'Add child' }));

    expect(onAddChild).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('form', { name: 'Add a child' })).not.toBeInTheDocument();
  });

  it('keeps what was typed, with the reason, when adding fails', async () => {
    const user = userEvent.setup();
    render(
      <ChildrenSection
        children={[]}
        onAddChild={vi.fn().mockRejectedValue({ response: { data: { message: 'Name is required' } } })}
      />,
    );

    await fillIn(user);
    await user.click(screen.getByRole('button', { name: 'Add child' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Name is required');
    expect(screen.getByLabelText('Full name')).toHaveValue('Jamie Rowe');
  });
});

describe('ChildrenSection rows', () => {
  it('shows the year and class, and flags a class entered for an earlier school year', () => {
    render(
      <ChildrenSection
        children={[
          {
            ...child,
            schoolCalendar: {
              classTeacher: 'Harriet',
              yearGroup: null,
              academicYear: '2025/26',
              currentYearGroup: 'Year 4',
              classIsCurrent: false,
            },
          },
          {
            ...child,
            id: 'chi-2',
            fullName: 'Mia Rowe',
            schoolCalendar: {
              classTeacher: 'Ana',
              yearGroup: null,
              academicYear: '2026/27',
              currentYearGroup: 'Year 1',
              classIsCurrent: true,
            },
          },
        ]}
      />,
    );

    const theo = screen.getByText('Theo Rowe').closest('li') as HTMLElement;
    expect(theo).toHaveTextContent("Year 4, Harriet's class · Test School");
    expect(theo).toHaveTextContent('Check the class for this school year');
    const mia = screen.getByText('Mia Rowe').closest('li') as HTMLElement;
    expect(mia).toHaveTextContent('School calendar linked');
    expect(mia).not.toHaveTextContent('Check the class');
  });

  it('offers no editing or adding without the handlers', () => {
    render(<ChildrenSection children={[child]} />);
    expect(screen.queryByRole('button', { name: 'Edit Theo Rowe' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add a child' })).not.toBeInTheDocument();
  });
});

describe('ChildrenSection school calendar link', () => {
  const linkToggle = "Suggest events from Term Time's school calendar";
  const classField = "Class (teacher's first name)";

  const renderEditor = (editing: Child) => {
    const onSaveSchoolCalendar = vi.fn().mockResolvedValue({});
    render(
      <ChildrenSection
        children={[editing]}
        childIdToEdit="chi-1"
        onUpdateChild={vi.fn().mockResolvedValue({})}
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
    await user.click(editor.getByRole('button', { name: 'Save changes' }));

    expect(onSaveSchoolCalendar).toHaveBeenCalledWith('chi-1', { classTeacher: 'Harriet', yearGroup: '' });
  });

  it('leaves an unchanged link alone, and unlinks a linked child', async () => {
    const user = userEvent.setup();
    const linked: Child = {
      ...child,
      schoolCalendar: {
        classTeacher: 'Harriet',
        yearGroup: null,
        academicYear: '2026/27',
        currentYearGroup: 'Year 3',
        classIsCurrent: true,
      },
    };
    const { onSaveSchoolCalendar, editor } = renderEditor(linked);

    expect(editor.getByRole('option', { name: 'From date of birth (Year 3)' })).toBeInTheDocument();
    await user.click(editor.getByLabelText(linkToggle));
    await user.click(editor.getByRole('button', { name: 'Save changes' }));
    expect(onSaveSchoolCalendar).toHaveBeenCalledWith('chi-1', null);
  });

  it('saves nothing to the link when it is unchanged and current', async () => {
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

    await user.click(editor.getByRole('button', { name: 'Save changes' }));
    expect(onSaveSchoolCalendar).not.toHaveBeenCalled();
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
    await user.click(editor.getByRole('button', { name: 'Save changes' }));
    expect(onSaveSchoolCalendar).toHaveBeenCalledWith('chi-1', { classTeacher: 'Harriet', yearGroup: '' });
  });
});
