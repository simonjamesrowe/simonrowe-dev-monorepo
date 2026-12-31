import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { apiClient } from '../lib/api/client';
import { familyWith, viewerMembership } from '../test/memberships';
import type { LearningDetail, LearningView } from '../types/learning';

import LearningPage from './LearningPage';

const base = '/families/fam/learning';
const week = (nickname: string) => ({
  nickname,
  days: [false, false, false, false, false, false, false],
  lines: [`${nickname} hasn’t played yet.`],
  wordsDue: null,
  wordsNext: '2027-01-08',
});
const detail = (nickname: string, over: Partial<LearningDetail> = {}): LearningDetail => ({
  week: week(nickname),
  known: [
    { subject: 'Spelling', got: 50, total: 200, of: 'words' },
    { subject: 'Reading', got: 0, total: 0, of: 'stories' },
  ],
  missed: [],
  papers: [],
  ...over,
});

let answers: Record<string, unknown>;
const view = (over: Partial<LearningView> = {}): LearningView => ({
  children: [{ childId: 'r', week: week('Pip') }, { childId: 's', week: week('Ziggy') }],
  gameUrl: null,
  weeklyEmail: true,
  ...over,
});

const open = () =>
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <LearningPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );

describe('LearningPage', () => {
  beforeEach(() => {
    answers = {
      '/families': [familyWith(viewerMembership())],
      '/families/fam/children': ['Robin Reed', 'Alex Reed', 'Sam Reed'].map((fullName) => ({
        id: fullName[0].toLowerCase(), familyId: 'fam', fullName, dateOfBirth: '2018-01-01',
      })),
      [base]: view(),
      [`${base}/r`]: detail('Pip', {
        missed: [{ question: 'Spell “minute”', put: '', answer: 'minute' }],
        papers: [{ id: 'p', title: 'Arithmetic', full: false, right: 9, total: 12, day: '2027-01-05' }],
      }),
      [`${base}/s`]: detail('Ziggy'),
      [`${base}/r/praise`]: [{ text: 'Brilliant!', signed: 'Nana', seenOn: '2027-01-05' }],
    };
    vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
      const found = Object.entries(answers).find(([path]) => url === path)?.[1];
      if (found === undefined) throw new Error(`No answer for ${url}`);
      return { data: found } as never;
    });
  });
  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it('shows a tab for each linked child only, and what each knows and finds tricky', async () => {
    open();
    const tabs = within(await screen.findByRole('group', { name: 'Child' }));
    expect(tabs.getAllByRole('button').map((tab) => tab.textContent)).toEqual(['Robin', 'Sam']);
    expect(await screen.findByText('50 of 200 words')).toBeInTheDocument();
    expect(screen.getByRole('row', { name: 'Spell “minute” Nothing minute' })).toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'SATs practice papers' })).toHaveTextContent('Arithmetic, short9 out of 12');

    await userEvent.click(tabs.getByRole('button', { name: 'Sam' }));
    expect(await screen.findByRole('heading', { name: 'What Sam knows so far' })).toBeInTheDocument();
    expect(screen.getByText("Nothing Sam hasn't since got right.")).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'SATs practice papers' })).not.toBeInTheDocument();
  });

  it('sends a well done, and remembers what the child calls the sender', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      data: [{ text: 'Well done, Robin!', signed: 'Nana', seenOn: null }, { text: 'Brilliant!', signed: 'Nana', seenOn: '2027-01-05' }],
    } as never);
    const { unmount } = open();
    await userEvent.click(await screen.findByRole('button', { name: 'Send Robin a well done' }));
    const form = within(screen.getByRole('form', { name: 'Send Robin a well done' }));
    expect(await form.findByText(/Seen/)).toHaveTextContent('“Brilliant!” from Nana. Seen');
    expect(form.getByRole('button', { name: 'Send' })).toBeDisabled();
    await userEvent.click(form.getByRole('button', { name: 'Well done, Robin!' }));
    await userEvent.type(form.getByLabelText('From, as Robin knows you'), 'Nana');
    await userEvent.click(form.getByRole('button', { name: 'Send' }));

    expect(post).toHaveBeenCalledWith(`${base}/r/praise`, { text: 'Well done, Robin!', signed: 'Nana' });
    expect(await form.findByText("Sent. Robin will see it as soon as they're playing.")).toBeInTheDocument();
    expect(form.getByText(/Not seen yet/)).toBeInTheDocument();
    expect(form.getByLabelText('Your message')).toHaveValue('');
    unmount();

    open();
    await userEvent.click(await screen.findByRole('button', { name: 'Send Robin a well done' }));
    expect(screen.getByLabelText('From, as Robin knows you')).toHaveValue('Nana');
  });

  it('keeps the message and says why when it could not be sent', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue({ response: { data: { message: 'They have ten waiting.' } } });
    open();
    await userEvent.click(await screen.findByRole('button', { name: 'Send Robin a well done' }));
    await userEvent.type(screen.getByLabelText('Your message'), 'Hello');
    await userEvent.type(screen.getByLabelText('From, as Robin knows you'), 'Nana');
    await userEvent.click(screen.getByRole('button', { name: 'Send' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('They have ten waiting.');
    expect(screen.getByLabelText('Your message')).toHaveValue('Hello');
  });

  it('turns the Sunday email off for the person looking', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: view({ weeklyEmail: false }) } as never);
    open();
    const box = await screen.findByRole('checkbox', { name: /Email me every Sunday/ });
    expect(box).toBeChecked();
    await userEvent.click(box);
    expect(put).toHaveBeenCalledWith(`${base}/email`, { on: false });
    await waitFor(() => expect(box).not.toBeChecked());
    expect(box).toBeEnabled();
  });

  it('opens the game only for somebody the game lets in', async () => {
    const { unmount } = open();
    await screen.findByText('50 of 200 words');
    expect(screen.queryByRole('link', { name: 'Open the game' })).not.toBeInTheDocument();
    unmount();
    answers[base] = view({ gameUrl: 'https://game.example/grown-ups' });
    open();
    expect(await screen.findByRole('link', { name: 'Open the game' })).toHaveAttribute('href', 'https://game.example/grown-ups');
  });

  it('says what to do when nobody is linked, and when it could not load', async () => {
    answers[base] = view({ children: [] });
    const { unmount } = open();
    expect(await screen.findByText(/No child is linked to the learning game yet/)).toBeInTheDocument();
    unmount();
    delete answers[base];
    open();
    expect(await screen.findByRole('alert')).toHaveTextContent("This didn't load.");
  });
});
