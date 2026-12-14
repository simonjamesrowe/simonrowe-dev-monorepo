import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { ToastProvider } from '../components/ui/ToastProvider';
import * as apiHooks from '../hooks/api';
import * as concernHooks from '../hooks/api/useConcerns';
import type { Event } from '../types/calendar';
import type { Concern } from '../types/concerns';

import ConcernsPage from './ConcernsPage';

vi.mock('../hooks/api', () => ({
  useFamilies: vi.fn(),
  useCurrentParentId: vi.fn(),
  useParentsWithInvited: vi.fn(),
  useChildren: vi.fn(),
  useEvents: vi.fn(),
}));

vi.mock('../hooks/api/useConcerns', () => ({
  useConcerns: vi.fn(),
  useConcern: vi.fn(),
  useCreateConcern: vi.fn(),
  useUpdateConcern: vi.fn(),
  useDeleteConcern: vi.fn(),
  useAddConcernEvidence: vi.fn(),
  useRemoveConcernEvidence: vi.fn(),
  useConcernEvidenceUrl: vi.fn(() => ({ url: null, failed: false })),
  downloadConcernEvidence: vi.fn(),
}));

const query = <T,>(data: T) => ({ data, isLoading: false, isError: false, refetch: vi.fn() }) as never;
const mutation = (mutateAsync: ReturnType<typeof vi.fn>) => ({ mutateAsync, isPending: false }) as never;

const alex = { id: 'alex', familyId: 'fam', fullName: 'Alex Morgan', role: 'primary' as const, status: 'active' };
const sam = { id: 'sam', familyId: 'fam', fullName: 'Sam Taylor', role: 'co-parent' as const, status: 'invited' };
const kids = [
  { id: 'c1', familyId: 'fam', fullName: 'Mia Morgan-Taylor', dateOfBirth: '2018-06-20' },
  { id: 'c2', familyId: 'fam', fullName: 'Leo Morgan-Taylor', dateOfBirth: '2016-04-11' },
];
/** Sam has the children every day from 1 December. */
const custody: Event[] = [{
  id: 'e1',
  type: 'custody',
  title: 'With Sam',
  startDate: '2026-12-01T00:00:00Z',
  endDate: '2026-12-31T00:00:00Z',
  allDay: true,
  parentId: 'sam',
  childIds: ['c1', 'c2'],
  notes: null,
  recurring: null,
}];

const concern = (overrides: Partial<Concern> & { title?: string; occurredOn?: string }): Concern => {
  const { title = 'Something', occurredOn = '2026-12-13', ...rest } = overrides;
  return {
    id: 'x',
    content: {
      occurredOn,
      occurredTime: '16:00',
      timeApproximate: true,
      childIds: ['c1'],
      category: 'SUPERVISION_SAFETY',
      custodyParentId: 'sam',
      source: 'CHILD_TOLD',
      title,
      whatHappened: 'She phoned me from home.',
      childWords: "I'm on my own",
      actionTaken: null,
    },
    evidence: [],
    revisionCount: 0,
    recordedAt: '2026-12-13T18:12:00Z',
    updatedAt: '2026-12-13T18:12:00Z',
    version: 1,
    ...rest,
  };
};

const create = vi.fn();
let entries: Concern[];

const renderPage = (path = '/concerns') =>
  render(
    <ToastProvider>
      <MemoryRouter initialEntries={[path]}>
        <ConcernsPage />
      </MemoryRouter>
    </ToastProvider>,
  );

describe('ConcernsPage', () => {
  beforeEach(() => {
    create.mockReset();
    create.mockImplementation(async ({ details }) => concern({ id: 'new', content: details }));
    entries = [
      concern({ id: 'a', title: 'Left at home on her own', evidence: [{
        id: 'f1', fileName: 'call-log.png', mimeType: 'image/png', size: 2048, sha256: 'a'.repeat(64),
        uploadedAt: '2026-12-13T18:12:00Z', removedAt: null,
      }] }),
      concern({ id: 'b', title: 'Handover late', occurredOn: '2026-11-28',
        content: { ...concern({}).content, title: 'Handover late', occurredOn: '2026-11-28', category: 'HANDOVER_CONTACT', childIds: ['c2'] },
        revisionCount: 2 }),
    ];
    vi.mocked(apiHooks.useFamilies).mockReturnValue(query([{ id: 'fam', name: 'Family' }]));
    vi.mocked(apiHooks.useCurrentParentId).mockReturnValue('alex');
    vi.mocked(apiHooks.useParentsWithInvited).mockReturnValue(query([alex, sam]));
    vi.mocked(apiHooks.useChildren).mockReturnValue(query(kids));
    vi.mocked(apiHooks.useEvents).mockReturnValue(query(custody));
    vi.mocked(concernHooks.useConcerns).mockImplementation(() => query(entries));
    vi.mocked(concernHooks.useConcern).mockReturnValue(query(undefined));
    vi.mocked(concernHooks.useCreateConcern).mockReturnValue(mutation(create));
    [
      concernHooks.useUpdateConcern,
      concernHooks.useDeleteConcern,
      concernHooks.useAddConcernEvidence,
      concernHooks.useRemoveConcernEvidence,
    ].forEach((hook) => vi.mocked(hook).mockReturnValue(mutation(vi.fn())));
  });

  it('says plainly that the log is private, and lists entries newest first', () => {
    renderPage();

    expect(screen.getByText(/Only you can see this page/)).toBeInTheDocument();
    const cards = screen.getAllByRole('button', { name: /Left at home|Handover late/ });
    expect(cards.map((card) => card.textContent)).toEqual([
      expect.stringContaining('Left at home on her own'),
      expect.stringContaining('Handover late'),
    ]);
    expect(cards[0]).toHaveTextContent('with Sam');
    expect(cards[1]).toHaveTextContent('corrected');
  });

  it('filters by child and by category', async () => {
    renderPage();
    const chips = within(screen.getByRole('group', { name: 'Show entries for' }));

    await userEvent.click(chips.getByRole('button', { name: /Leo/ }));
    expect(screen.queryByRole('button', { name: /Left at home/ })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Handover late/ })).toBeInTheDocument();

    await userEvent.click(chips.getByRole('button', { name: /Supervision & safety/ }));
    expect(screen.getByRole('button', { name: /Left at home/ })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Handover late/ })).not.toBeInTheDocument();
  });

  it('fills in who had the children from the custody calendar and saves the entry', async () => {
    entries = [];
    renderPage('/concerns?new=1');

    expect(screen.getByRole('heading', { name: 'Record a concern' })).toBeInTheDocument();
    await userEvent.clear(screen.getByLabelText('When did it happen?'));
    await userEvent.type(screen.getByLabelText('When did it happen?'), '2026-12-13');
    expect(screen.getByLabelText('Who had them?')).toHaveValue('sam');
    expect(screen.getByText('From the custody calendar.')).toBeInTheDocument();

    await userEvent.click(screen.getByLabelText('Mia'));
    await userEvent.type(screen.getByLabelText('Summary'), 'Left at home on her own');
    await userEvent.type(screen.getByLabelText('What happened'), 'She phoned me from home.');
    await userEvent.click(screen.getByLabelText('Child told me'));
    await userEvent.click(screen.getByRole('button', { name: 'Save to my log' }));

    expect(create).toHaveBeenCalledWith(expect.objectContaining({
      familyId: 'fam',
      files: [],
      details: expect.objectContaining({
        occurredOn: '2026-12-13',
        childIds: ['c1'],
        custodyParentId: 'sam',
        source: 'CHILD_TOLD',
        title: 'Left at home on her own',
        whatHappened: 'She phoned me from home.',
      }),
    }));
  });

  it('will not save without the children, a summary and what happened', async () => {
    entries = [];
    renderPage('/concerns?new=1');

    await userEvent.click(screen.getByRole('button', { name: 'Save to my log' }));
    expect(screen.getByRole('alert')).toHaveTextContent('Choose which children this is about.');
    expect(create).not.toHaveBeenCalled();
  });

  it('opens an entry with its evidence fingerprint and its earlier wording', async () => {
    const detail = {
      ...entries[0],
      revisionCount: 1,
      revisions: [{ replacedAt: '2026-12-13T21:28:00Z', content: { ...entries[0].content, title: 'First go' } }],
    };
    vi.mocked(concernHooks.useConcern).mockReturnValue(query(detail));
    renderPage('/concerns?concern=a');

    expect(screen.getByText('call-log.png')).toBeInTheDocument();
    expect(screen.getByText(/fingerprint aaaa…aaaa/)).toBeInTheDocument();
    expect(screen.getByText('Earlier versions (1)')).toBeInTheDocument();
    expect(screen.getByText('First go')).toBeInTheDocument();
  });
});
