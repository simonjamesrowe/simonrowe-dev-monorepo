import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

import type { Parent } from '../../lib/api/client';

import { ParentsCard } from './ParentsCard';

const alex: Parent = {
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

const jordan: Parent = {
  ...alex,
  id: 'par-2',
  fullName: 'Jordan Rowe',
  email: 'jordan@example.com',
  role: 'co-parent',
  auth0Id: 'auth0|2',
};

describe('ParentsCard', () => {
  it("lets a primary parent change the other parent's role, never their own", async () => {
    const user = userEvent.setup();
    const onAssignRole = vi.fn();
    render(<ParentsCard parents={[alex, jordan]} currentParentId="par-1" onAssignRole={onAssignRole} />);

    expect(screen.getByText('You')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Make Alex Rowe/ })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Make Jordan Rowe a primary parent' }));

    expect(onAssignRole).toHaveBeenCalledWith('par-2', 'primary');
  });

  it('offers a co-parent no role changes, since the API refuses them', () => {
    render(<ParentsCard parents={[alex, jordan]} currentParentId="par-2" onAssignRole={vi.fn()} />);
    expect(screen.queryByRole('button', { name: /^Make / })).not.toBeInTheDocument();
  });
});
