import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';

import type { InvitationHistory as History } from '../../lib/api/client';
import { apiClient } from '../../lib/api/client';

import { InvitationHistory } from './InvitationHistory';

const history: History = {
  invitationId: 'inv-1',
  status: 'pending',
  email: 'new@example.com',
  role: 'co-parent',
  expiresAt: '2026-12-18T19:23:00Z',
  counts: { invitations: 3, emailed: 1, notEmailed: 2, failed: 0, linksCopied: 1, opened: 0 },
  firstSentAt: '2026-10-08T13:59:00Z',
  lastEmailedAt: '2026-12-07T10:46:00Z',
  lastOpenedAt: null,
  entries: [
    { at: '2026-10-08T13:59:00Z', action: 'create', email: 'old@example.com', delivery: 'not-sent', inferred: true },
    { at: '2026-10-14T05:39:00Z', action: 'resend', email: 'old@example.com', delivery: 'not-sent', inferred: true },
    { at: '2026-12-06T21:09:00Z', action: 'copy-link', email: 'old@example.com', delivery: null, inferred: false },
    {
      at: '2026-12-07T10:46:00Z',
      action: 'change-email',
      email: 'new@example.com',
      previousEmail: 'old@example.com',
      delivery: 'sent',
      inferred: false,
    },
  ],
};

function renderHistory() {
  vi.spyOn(apiClient, 'get').mockResolvedValue({ data: history } as never);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <InvitationHistory invitationId="inv-1" now={new Date('2026-12-13T12:00:00Z')} />
    </QueryClientProvider>,
  );
}

describe('InvitationHistory', () => {
  afterEach(() => vi.restoreAllMocks());

  it('says how many invitations were sent and how many were really emailed', async () => {
    renderHistory();

    const stats = await screen.findByRole('group', { name: 'Invitation history' }).catch(() => null);
    expect(stats).toBeNull();
    expect(await screen.findByText('Invitations sent')).toBeInTheDocument();
    expect(screen.getByText('Actually emailed').nextSibling).toHaveTextContent('1');
    expect(screen.getByText('Never left CoParent').nextSibling).toHaveTextContent('2');
    expect(screen.getByText('Links you copied').nextSibling).toHaveTextContent('1');
    expect(screen.getByText(/3 invitations since Thursday 8 October 2026 \(66 days\)/)).toBeInTheDocument();
    expect(screen.getByText(/No record of the link being opened/)).toBeInTheDocument();
    expect(apiClient.get).toHaveBeenCalledWith('/invitations/inv-1/history');
  });

  it('lists every entry with what happened to each send', async () => {
    const user = userEvent.setup();
    renderHistory();

    await user.click(await screen.findByText(/Full history · 4 entries/));
    const items = screen.getAllByRole('listitem');
    expect(items).toHaveLength(4);
    expect(within(items[0]).getByText('Invited')).toBeInTheDocument();
    expect(within(items[0]).getByText('Not emailed')).toBeInTheDocument();
    expect(within(items[1]).getByText('Resent')).toBeInTheDocument();
    expect(within(items[2]).getByText('You copied the link')).toBeInTheDocument();
    expect(within(items[3]).getByText('new@example.com (was old@example.com)')).toBeInTheDocument();
    expect(within(items[3]).getByText('Emailed')).toBeInTheDocument();
  });

  it('prints only the history', async () => {
    const user = userEvent.setup();
    const print = vi.spyOn(window, 'print').mockImplementation(() => {
      expect(document.body).toHaveClass('cp-printing');
      expect(document.querySelector('.cp-print-target')).not.toBeNull();
      expect(document.querySelector('.cp-print-target details')).toHaveProperty('open', true);
    });
    renderHistory();

    await user.click(await screen.findByRole('button', { name: /Print or save as PDF/ }));

    expect(print).toHaveBeenCalledOnce();
    expect(document.body).not.toHaveClass('cp-printing');
    expect(document.querySelector('.cp-print-target')).toBeNull();
  });
});
