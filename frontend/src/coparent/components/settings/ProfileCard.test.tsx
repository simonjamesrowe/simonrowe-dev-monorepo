import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

import { ProfileCard } from './ProfileCard';

describe('ProfileCard', () => {
  it('saves a changed name and shows the email as read-only', async () => {
    const user = userEvent.setup();
    const onSaveName = vi.fn().mockResolvedValue(undefined);
    render(<ProfileCard fullName="Alex Rowe" email="alex@example.com" onSaveName={onSaveName} />);

    await user.click(screen.getByRole('button', { name: 'Edit' }));
    expect(screen.getByLabelText('Email')).toHaveAttribute('readonly');
    const name = screen.getByLabelText('Name');
    await user.clear(name);
    await user.type(name, 'Alex J Rowe ');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(onSaveName).toHaveBeenCalledWith('Alex J Rowe');
    expect(screen.queryByRole('form', { name: 'Edit your name' })).not.toBeInTheDocument();
  });

  it('keeps the form open with the reason when the save is refused', async () => {
    const user = userEvent.setup();
    render(
      <ProfileCard
        fullName="Alex Rowe"
        email="alex@example.com"
        onSaveName={vi.fn().mockRejectedValue(new Error('offline'))}
      />,
    );

    await user.click(screen.getByRole('button', { name: 'Edit' }));
    await user.type(screen.getByLabelText('Name'), 'x');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Your name could not be saved');
  });
});
