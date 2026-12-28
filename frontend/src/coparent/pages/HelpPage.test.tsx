import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import { clearPendingInvite, savePendingInvite } from '../lib/invitations/pendingInvite';

import HelpPage from './HelpPage';

const show = () =>
  render(
    <MemoryRouter>
      <HelpPage />
    </MemoryRouter>,
  );

describe('HelpPage', () => {
  beforeEach(clearPendingInvite);
  afterEach(cleanup);

  it('plays the joining video, and says what it says in writing', () => {
    show();

    const video = screen.getByLabelText('How to join a family on CoParent');
    expect(video.querySelector('source')).toHaveAttribute('src', '/videos/coparent-join.mp4');
    expect(video).toHaveAttribute('poster', '/videos/coparent-join-poster.jpg');
    // Opened from an email on a phone: nothing downloads until play is pressed.
    expect(video).toHaveAttribute('preload', 'none');
    expect(screen.getByText(/you need to create an account to get in/)).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Continue with Google' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Email and password' })).toBeInTheDocument();
  });

  it('opens an answer when its question is pressed', async () => {
    show();
    const answer = screen.getByText(/looks after signing in for CoParent/);
    expect(answer).not.toBeVisible();

    await userEvent.click(screen.getByText('The page says “Welcome” and “dev-igsu3mpz”. Is it safe?'));
    expect(answer).toBeVisible();
  });

  it('leads back to the invitation only when this phone is holding one', () => {
    show();
    expect(screen.queryByRole('link', { name: 'Open my invitation' })).not.toBeInTheDocument();
    expect(screen.getByText(/Go back to your invitation email/)).toBeInTheDocument();
    cleanup();

    savePendingInvite('3f1c2a9e-7b4d-4c1a-9e2f-0a1b2c3d4e5f');
    show();
    expect(screen.getByRole('link', { name: 'Open my invitation' })).toHaveAttribute(
      'href',
      '/invitations/accept',
    );
  });
});
