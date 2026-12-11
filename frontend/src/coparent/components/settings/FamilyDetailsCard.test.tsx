import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

import type { Family } from '../../lib/api/client';

import { FamilyDetailsCard } from './FamilyDetailsCard';

const family: Family = {
  id: 'fam-1',
  name: 'Rowe Family',
  timeZone: 'Europe/London',
  parentIds: [],
  childIds: [],
  invitationIds: [],
  createdAt: '2026-02-01T00:00:00Z',
};

describe('FamilyDetailsCard', () => {
  it('shows the details and offers no Edit without a way to save', () => {
    render(<FamilyDetailsCard family={family} />);
    expect(screen.getByText('Rowe Family')).toBeInTheDocument();
    expect(screen.getByText(/^London · Europe\/London/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
  });

  it('sends only the name when only the name changed', async () => {
    const user = userEvent.setup();
    const onSave = vi.fn().mockResolvedValue(undefined);
    render(<FamilyDetailsCard family={family} onSave={onSave} />);

    await user.click(screen.getByRole('button', { name: 'Edit' }));
    const save = screen.getByRole('button', { name: 'Save changes' });
    expect(save).toBeDisabled();
    const name = screen.getByLabelText('Family name');
    await user.clear(name);
    await user.type(name, '  The Rowes ');
    await user.click(save);

    expect(onSave).toHaveBeenCalledWith({ name: 'The Rowes' });
    expect(screen.queryByRole('form', { name: 'Edit family details' })).not.toBeInTheDocument();
  });

  it('picks a time zone by typing a city and pressing Enter, and sends only the zone', async () => {
    const user = userEvent.setup();
    const onSave = vi.fn().mockResolvedValue(undefined);
    render(<FamilyDetailsCard family={family} onSave={onSave} />);

    await user.click(screen.getByRole('button', { name: 'Edit' }));
    const zone = screen.getByRole('combobox', { name: 'Time zone' });
    await user.click(zone);
    expect(screen.getByRole('listbox', { name: 'Time zones' })).toBeInTheDocument();
    await user.type(zone, 'new y');
    expect(screen.getAllByRole('option')[0]).toHaveTextContent('New York');
    await user.keyboard('{Enter}');

    expect(screen.queryByRole('listbox')).not.toBeInTheDocument();
    expect((zone as HTMLInputElement).value).toMatch(/^New York · America\/New York/);
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(onSave).toHaveBeenCalledWith({ timeZone: 'America/New_York' });
  });

  it('keeps the zone when the search is left without choosing, and Escape closes only the list', async () => {
    const user = userEvent.setup();
    render(<FamilyDetailsCard family={family} onSave={vi.fn()} />);

    await user.click(screen.getByRole('button', { name: 'Edit' }));
    const zone = screen.getByRole('combobox', { name: 'Time zone' });
    await user.click(zone);
    await user.type(zone, 'tok');
    await user.keyboard('{Escape}');

    expect(screen.getByRole('form', { name: 'Edit family details' })).toBeInTheDocument();
    expect((zone as HTMLInputElement).value).toMatch(/^London/);
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled();

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('form', { name: 'Edit family details' })).not.toBeInTheDocument();
  });

  it('says when nothing matches the search', async () => {
    const user = userEvent.setup();
    render(<FamilyDetailsCard family={family} onSave={vi.fn()} />);
    await user.click(screen.getByRole('button', { name: 'Edit' }));
    const zone = screen.getByRole('combobox', { name: 'Time zone' });
    await user.click(zone);
    await user.type(zone, 'zzqx');
    expect(screen.getByText('No time zone matches “zzqx”.')).toBeInTheDocument();
  });

  it('stays in the form with the reason when the save is refused', async () => {
    const user = userEvent.setup();
    render(
      <FamilyDetailsCard
        family={family}
        onSave={vi.fn().mockRejectedValue({ response: { data: { message: 'Unknown time zone' } } })}
      />,
    );

    await user.click(screen.getByRole('button', { name: 'Edit' }));
    await user.type(screen.getByLabelText('Family name'), '!');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Unknown time zone');
    expect(screen.getByRole('form', { name: 'Edit family details' })).toBeInTheDocument();
  });
});
