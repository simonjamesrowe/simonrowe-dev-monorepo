import { useAuth0 } from '@auth0/auth0-react';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { useAcceptInvitation, type MyInvitation } from '../../hooks/api/useInvitations';

import { PendingInvitations } from './PendingInvitations';

vi.mock('@auth0/auth0-react', () => ({ useAuth0: vi.fn() }));
vi.mock('../../hooks/api/useInvitations', () => ({ useAcceptInvitation: vi.fn() }));

const invitation: MyInvitation = {
  id: '6ac793965311c83d166caa7c',
  familyName: 'Rowe family',
  invitedBy: 'Simon Rowe',
  role: 'co-parent',
  expiresAt: '2026-12-16T14:45:00Z',
};

const mutate = vi.fn();
const loginWithRedirect = vi.fn();
const onSetUpOwnFamily = vi.fn();

function renderCard() {
  return render(
    <MemoryRouter initialEntries={['/onboarding']}>
      <Routes>
        <Route
          path="/onboarding"
          element={<PendingInvitations invitations={[invitation]} onSetUpOwnFamily={onSetUpOwnFamily} />}
        />
        <Route path="/dashboard" element={<p>Dashboard</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('PendingInvitations', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(useAuth0).mockReturnValue({
      getIdTokenClaims: vi.fn().mockResolvedValue({ __raw: 'id-token' }),
      loginWithRedirect,
    } as unknown as ReturnType<typeof useAuth0>);
    vi.mocked(useAcceptInvitation).mockReturnValue({ mutate } as unknown as ReturnType<
      typeof useAcceptInvitation
    >);
  });

  it('joins the family it was invited to, proving the address with the sign-in', async () => {
    mutate.mockImplementation((_request, { onSuccess }) => onSuccess({}));
    renderCard();

    expect(screen.getByText('From Simon Rowe, as a parent')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Join Rowe family' }));

    expect(mutate.mock.calls[0][0]).toEqual({ invitationId: invitation.id, idToken: 'id-token' });
    expect(screen.getByText('Dashboard')).toBeInTheDocument();
  });

  it('asks for a fresh sign-in when the last one is too old to prove the address', async () => {
    mutate.mockImplementation((_request, { onError }) =>
      onError({ response: { status: 403, data: { code: 'sign_in_again', message: 'x' } } }),
    );
    renderCard();

    await userEvent.click(screen.getByRole('button', { name: 'Join Rowe family' }));
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(loginWithRedirect).toHaveBeenCalledWith({
      authorizationParams: { max_age: 0, prompt: 'login' },
      appState: { returnTo: '/onboarding' },
    });
  });

  it("shows the server's reason when it refuses", async () => {
    mutate.mockImplementation((_request, { onError }) =>
      onError({ response: { status: 403, data: { message: 'Use the link in your invitation email' } } }),
    );
    renderCard();

    await userEvent.click(screen.getByRole('button', { name: 'Join Rowe family' }));
    expect(screen.getByRole('alert')).toHaveTextContent('Use the link in your invitation email');
  });

  it('still lets someone set up a family of their own', async () => {
    renderCard();
    await userEvent.click(screen.getByRole('button', { name: 'Set up my own family instead' }));
    expect(onSetUpOwnFamily).toHaveBeenCalled();
  });
});
