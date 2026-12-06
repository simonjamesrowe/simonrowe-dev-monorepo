import { act, fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { createRef } from 'react';
import { describe, expect, it, vi } from 'vitest';

import { EventCreationForm, type EventCreationFormRef } from './EventCreationForm';

const parents = [
  {
    id: 'parent-1',
    name: 'Alex',
    fullName: 'Alex Rowe',
    email: 'alex@example.com',
    color: 'violet',
    avatarUrl: null,
  },
  {
    id: 'parent-2',
    name: 'Sam',
    fullName: 'Sam Rowe',
    email: 'sam@example.com',
    color: 'sky',
    avatarUrl: null,
  },
];

const children = [
  {
    id: 'child-1',
    name: 'Theo',
    fullName: 'Theo Rowe',
    birthdate: '2016-04-22',
    avatarUrl: null,
  },
];

describe('EventCreationForm', () => {
  it('renders core form fields', () => {
    render(
      <EventCreationForm
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate="2026-02-20"
      />,
    );

    expect(screen.getByPlaceholderText('e.g. Football training')).toBeInTheDocument();
    expect(screen.getByText('Start date')).toBeInTheDocument();
    expect(screen.getByText('End date')).toBeInTheDocument();
    expect(screen.getByText('Event type')).toBeInTheDocument();
  });

  it.each([
    ['2026-10-10', 'Sa'],
    ['2026-10-11', 'Su'],
    ['2026-10-12', 'M'],
  ])('repeats a series started on %s on that weekday (%s)', async (initialDate, label) => {
    const user = userEvent.setup();
    render(
      <EventCreationForm
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate={initialDate}
      />,
    );

    await user.click(screen.getByRole('button', { name: 'Every week' }));

    const pressed = screen
      .getAllByRole('button', { pressed: true })
      .map((button) => button.textContent);
    expect(pressed).toContain(label);
    expect(pressed.filter((text) => ['M', 'Tu', 'W', 'Th', 'F', 'Sa', 'Su'].includes(text ?? ''))).toEqual([label]);
  });

  it('validates required fields (title and date)', async () => {
    const user = userEvent.setup();
    const onValidationChange = vi.fn();

    render(
      <EventCreationForm
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate="2026-02-20"
        onValidationChange={onValidationChange}
      />,
    );

    expect(onValidationChange).toHaveBeenCalledWith(false);

    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Science Fair');
    expect(onValidationChange).toHaveBeenLastCalledWith(true);
  });

  it('submits event payload with expected shape', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    const ref = createRef<EventCreationFormRef>();

    render(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate="2026-02-20"
        onSubmit={onSubmit}
      />,
    );

    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Parent Conference');

    await act(async () => {
      ref.current?.submit();
    });

    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        title: 'Parent Conference',
        type: 'activity',
        startDate: '2026-02-20',
        childIds: ['child-1'],
      }),
    );
  });

  it('supports event type selection', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    const ref = createRef<EventCreationFormRef>();

    render(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate="2026-02-20"
        onSubmit={onSubmit}
      />,
    );

    await user.click(screen.getByRole('button', { name: /custody/i }));
    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Custody block');

    await act(async () => {
      ref.current?.submit();
    });

    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        type: 'custody',
        allDay: true,
      }),
    );
  });

  it('captures scheduling, recurrence, ownership, and context changes', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    const ref = createRef<EventCreationFormRef>();
    const { container } = render(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate="2026-02-20"
        onSubmit={onSubmit}
      />,
    );

    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Weekly therapy');
    const customType = screen.getByPlaceholderText('e.g. Therapy, Travel, Birthday');
    await user.clear(customType);
    await user.type(customType, 'therapy');

    const allDay = container.querySelector('input[type="checkbox"]');
    expect(allDay).not.toBeNull();
    await user.click(allDay as HTMLInputElement);
    await user.click(allDay as HTMLInputElement);

    const dateInputs = container.querySelectorAll<HTMLInputElement>('input[type="date"]');
    fireEvent.pointerDown(dateInputs[0]);
    fireEvent.mouseDown(dateInputs[0]);
    await user.clear(dateInputs[0]);
    await user.type(dateInputs[0], '2026-03-02');
    await user.clear(dateInputs[1]);
    await user.type(dateInputs[1], '2026-03-02');

    const timeInputs = container.querySelectorAll<HTMLInputElement>('input[type="time"]');
    await user.clear(timeInputs[0]);
    await user.type(timeInputs[0], '09:30');
    await user.clear(timeInputs[1]);
    await user.type(timeInputs[1], '10:30');

    await user.click(screen.getByRole('button', { name: 'Every week' }));
    await user.click(screen.getAllByRole('button', { name: 'M' })[0]);

    const samButtons = screen.getAllByRole('button', { name: /^Sam/ });
    await user.click(samButtons[0]);
    await user.type(screen.getByPlaceholderText('Add location or address'), 'Community Centre');
    await user.type(
      screen.getByPlaceholderText('Reminders, what to bring and anything else'),
      'Bring paperwork',
    );

    await act(async () => {
      ref.current?.submit();
    });

    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        type: 'therapy',
        startDate: '2026-03-02',
        startTime: '09:30',
        endTime: '10:30',
        parentId: null,
        // Choosing Sam replaces "whoever has the children", so Sam is a person's choice.
        parentIds: ['parent-2'],
        parentsFromCustody: false,
        childIds: ['child-1'],
        location: 'Community Centre',
        notes: 'Bring paperwork',
        recurring: expect.objectContaining({ frequency: 'weekly' }),
      }),
    );
  });

  it('marks a new activity with whoever has the children unless somebody is chosen', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    const ref = createRef<EventCreationFormRef>();
    const rota = {
      id: 'rota',
      type: 'custody',
      title: 'Custody rota',
      startDate: '2026-11-30',
      allDay: true,
      parentId: null,
      childIds: ['child-1'],
      notes: null,
      recurring: {
        frequency: 'rota' as const,
        rota: [
          { parentId: 'parent-1', days: 2 },
          { parentId: 'parent-2', days: 2 },
          { parentId: 'parent-1', days: 5 },
          { parentId: 'parent-2', days: 5 },
        ],
      },
    };
    render(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate="2026-12-02"
        familyEvents={[rota]}
        onSubmit={onSubmit}
      />,
    );
    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Football');

    const whoever = screen.getByRole('button', { name: /Whoever has the children \(Sam that day\)/ });
    expect(whoever).toHaveAttribute('aria-pressed', 'true');
    await act(async () => {
      ref.current?.submit();
    });
    expect(onSubmit).toHaveBeenLastCalledWith(
      expect.objectContaining({ parentIds: [], parentsFromCustody: true }),
    );

    // Choosing a parent and then unchoosing them goes back to whoever has the children.
    await user.click(screen.getAllByRole('button', { name: /^Alex/ })[0]);
    expect(whoever).toHaveAttribute('aria-pressed', 'false');
    await user.click(screen.getAllByRole('button', { name: /^Alex/ })[0]);
    expect(whoever).toHaveAttribute('aria-pressed', 'true');
  });

  it('keeps a rota whole when it is edited, naming no parent of its own', async () => {
    const onSubmit = vi.fn();
    const ref = createRef<EventCreationFormRef>();
    const blocks = [
      { parentId: 'parent-1', days: 2 },
      { parentId: 'parent-2', days: 2 },
    ];
    render(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialEvent={{
          id: 'rota',
          type: 'custody',
          title: 'Custody rota',
          startDate: '2026-11-30',
          allDay: true,
          parentId: null,
          childIds: ['child-1'],
          recurring: { frequency: 'rota', rota: blocks },
          parentsFromCustody: false,
        }}
        onSubmit={onSubmit}
      />,
    );

    expect(screen.getByTestId('rota-summary')).toHaveTextContent(
      'Alex 2 days, Sam 2 · every 4 days',
    );
    expect(screen.queryByText('Who has the children?')).not.toBeInTheDocument();
    await act(async () => {
      ref.current?.submit();
    });
    const [[submitted]] = onSubmit.mock.calls;
    expect(submitted.parentId).toBeNull();
    expect(submitted.parentsFromCustody).toBe(false);
    expect(submitted.recurring).toEqual({ frequency: 'rota', rota: blocks, excludedDates: [] });
  });

  it('keeps an open-ended series open-ended when it is edited', async () => {
    const onSubmit = vi.fn();
    const ref = createRef<EventCreationFormRef>();
    render(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialEvent={{
          id: 'series',
          title: 'Football training',
          type: 'activity',
          startDate: '2026-09-29',
          startTime: '18:00',
          endTime: '19:00',
          allDay: false,
          childIds: ['child-1'],
          recurring: { frequency: 'weekly', days: ['tuesday'], excludedDates: ['2026-10-27'] },
        }}
        onSubmit={onSubmit}
      />,
    );

    expect(screen.getByText('Repeat until')).toBeInTheDocument();
    expect(screen.getByText('No end date — keeps repeating.')).toBeInTheDocument();

    await act(async () => {
      ref.current?.submit();
    });

    const [[submitted]] = onSubmit.mock.calls;
    expect(submitted.endDate).toBeUndefined();
    expect(submitted.recurring).toEqual({
      frequency: 'weekly',
      days: ['tuesday'],
      excludedDates: ['2026-10-27'],
    });
  });

  it('sends the latest skipped dates rather than the ones loaded when the form opened', async () => {
    const onSubmit = vi.fn();
    const ref = createRef<EventCreationFormRef>();
    const series = {
      id: 'series',
      title: 'Swimming',
      type: 'activity',
      startDate: '2026-09-28',
      allDay: false,
      childIds: ['child-1'],
      recurring: {
        frequency: 'weekly' as const,
        days: ['monday'],
        excludedDates: ['2026-10-26'],
      },
    };
    const { rerender } = render(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialEvent={series}
        onSubmit={onSubmit}
      />,
    );

    // A date was restored in the drawer while the form stayed open.
    rerender(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialEvent={{ ...series, recurring: { ...series.recurring, excludedDates: [] } }}
        onSubmit={onSubmit}
      />,
    );
    await act(async () => {
      ref.current?.submit();
    });

    expect(onSubmit.mock.calls[0][0].recurring.excludedDates).toEqual([]);
  });

  it('starts a new series with no end date and restores one when repeating is turned off', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    const ref = createRef<EventCreationFormRef>();
    const { container } = render(
      <EventCreationForm
        ref={ref}
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate="2026-10-06"
        onSubmit={onSubmit}
      />,
    );
    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Cricket');
    const endDate = () => container.querySelectorAll<HTMLInputElement>('input[type="date"]')[1];

    await user.click(screen.getByRole('button', { name: 'Every week' }));
    expect(endDate().value).toBe('');

    await user.type(endDate(), '2026-12-18');
    await user.click(screen.getByRole('button', { name: 'Remove end date' }));
    expect(endDate().value).toBe('');

    await user.click(screen.getByRole('button', { name: 'Does not repeat' }));
    expect(endDate().value).toBe('2026-10-06');
    await act(async () => {
      ref.current?.submit();
    });
    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({ endDate: '2026-10-06', recurring: null }),
    );
  });

  it('selects every child once they load, and will not save an event with none', async () => {
    const user = userEvent.setup();
    const onValidationChange = vi.fn();
    const ref = createRef<EventCreationFormRef>();
    const onSubmit = vi.fn();
    const props = {
      parents,
      currentParentId: 'parent-1',
      initialDate: '2026-10-07',
      onValidationChange,
      onSubmit,
    };
    // The family's children arrive after the drawer has mounted.
    const { rerender } = render(<EventCreationForm ref={ref} {...props} children={[]} />);
    rerender(<EventCreationForm ref={ref} {...props} children={children} />);
    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Dentist');

    expect(onValidationChange).toHaveBeenLastCalledWith(true);
    await user.click(screen.getByRole('button', { name: 'Theo' }));
    expect(onValidationChange).toHaveBeenLastCalledWith(false);

    await act(async () => {
      await ref.current?.submit();
    });
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('sums the event up in one line and asks about parents once', async () => {
    const user = userEvent.setup();
    render(
      <EventCreationForm
        parents={parents}
        children={children}
        currentParentId="parent-1"
        initialDate="2026-10-13"
      />,
    );

    await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Football training');
    expect(screen.getByTestId('event-summary')).toHaveTextContent(
      'Theo — Football training · Tue 13 Oct, 16:00–17:30',
    );
    expect(screen.getByText('Who is going?')).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: /^Alex/ })).toHaveLength(1);

    await user.click(screen.getByRole('button', { name: 'Every week' }));
    ['M', 'Tu', 'W', 'Th', 'F', 'Sa', 'Su'].forEach((day) => {
      const button = screen.getByRole('button', { name: day });
      if (button.getAttribute('aria-pressed') === 'true') fireEvent.click(button);
    });
    await user.click(screen.getByRole('button', { name: 'Tu' }));
    await user.click(screen.getByRole('button', { name: 'Th' }));
    expect(screen.getByTestId('event-summary')).toHaveTextContent('every Tue and Thu');

    await user.click(screen.getByRole('button', { name: /custody/i }));
    expect(screen.getByText('Who has the children?')).toBeInTheDocument();
    expect(screen.queryByText('Who is going?')).not.toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: /^Alex/ })).toHaveLength(1);
    expect(screen.getByTestId('event-summary')).toHaveTextContent(
      'Theo — Football training with Alex · Tue 13 Oct, all day',
    );
  });

  describe('Only parents can see this', () => {
    it('is off by default, and sends true once ticked', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      const ref = createRef<EventCreationFormRef>();
      render(
        <EventCreationForm
          ref={ref}
          parents={parents}
          children={children}
          currentParentId="parent-1"
          initialDate="2026-02-20"
          onSubmit={onSubmit}
        />,
      );

      const box = screen.getByRole('checkbox', { name: /Only parents can see this/ });
      expect(box).not.toBeChecked();
      await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Mediation');
      await user.click(box);
      await act(async () => {
        ref.current?.submit();
      });

      expect(onSubmit.mock.calls[0][0].parentsOnly).toBe(true);
    });

    it('keeps a saved parents-only event parents-only when it is edited', async () => {
      const onSubmit = vi.fn();
      const ref = createRef<EventCreationFormRef>();
      render(
        <EventCreationForm
          ref={ref}
          parents={parents}
          children={children}
          currentParentId="parent-1"
          initialEvent={{
            id: 'solicitor',
            type: 'other',
            title: 'Solicitor',
            startDate: '2026-02-20',
            allDay: true,
            parentId: null,
            parentIds: ['parent-1'],
            childIds: ['child-1'],
            recurring: null,
            parentsOnly: true,
          }}
          onSubmit={onSubmit}
        />,
      );

      expect(screen.getByRole('checkbox', { name: /Only parents can see this/ })).toBeChecked();
      await act(async () => {
        ref.current?.submit();
      });
      expect(onSubmit.mock.calls[0][0].parentsOnly).toBe(true);
    });

    it('is not offered for custody, which is never hidden', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      const ref = createRef<EventCreationFormRef>();
      render(
        <EventCreationForm
          ref={ref}
          parents={parents}
          children={children}
          currentParentId="parent-1"
          initialDate="2026-02-20"
          onSubmit={onSubmit}
        />,
      );

      await user.type(screen.getByPlaceholderText('e.g. Football training'), 'Weekend');
      await user.click(screen.getByRole('checkbox', { name: /Only parents can see this/ }));
      await user.click(screen.getByRole('button', { name: /^Custody/ }));

      expect(screen.queryByRole('checkbox', { name: /Only parents can see this/ })).not.toBeInTheDocument();
      await act(async () => {
        ref.current?.submit();
      });
      expect(onSubmit.mock.calls[0][0].parentsOnly).toBe(false);
    });
  });
});
