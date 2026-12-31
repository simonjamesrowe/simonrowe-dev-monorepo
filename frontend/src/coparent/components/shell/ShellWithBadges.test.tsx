import { render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import * as apiHooks from '../../hooks/api';
import type { FamilyPermission } from '../../lib/api/client';
import { coParentMembership, familyWith, viewerMembership } from '../../test/memberships';

import type { NavigationItem } from './AppShell';
import { ShellWithBadges } from './ShellWithBadges';

vi.mock('../assistant', () => ({ QuickAddDrawer: () => null }));

vi.mock('../../hooks/api', () => ({
  useFamilies: vi.fn(),
  useExpenseSummary: vi.fn(() => ({ data: undefined })),
  useSchoolOffers: vi.fn(() => ({ data: undefined })),
  useDocuments: vi.fn(() => ({ data: undefined })),
  useLearning: vi.fn(() => ({ data: undefined })),
}));

const item = (label: string, href: string, permission?: FamilyPermission): NavigationItem => ({
  label,
  href,
  permission,
});

// The same items, and permissions, as App.tsx.
const NAV = [
  item('Dashboard', '/dashboard'),
  item('Calendar', '/calendar', 'CALENDAR_READ'),
  item('Messages', '/messages', 'MESSAGES'),
  item('Expenses', '/expenses', 'EXPENSES'),
  item('Documents', '/documents', 'DOCUMENTS_READ_SHARED'),
  item('Learning', '/learning', 'LEARNING'),
  item('Contacts', '/contacts', 'CONTACTS_READ'),
  item('Settings', '/settings'),
];

const renderShell = () =>
  render(
    <ShellWithBadges navigationItems={NAV} assistantEnabled user={{ name: 'Pat Morgan' }}>
      <p>Content</p>
    </ShellWithBadges>,
  );

const families = (membership: ReturnType<typeof viewerMembership>) =>
  vi.mocked(apiHooks.useFamilies).mockReturnValue({
    data: [familyWith(membership)],
    isLoading: false,
  } as never);

describe('ShellWithBadges', () => {
  beforeEach(() => vi.clearAllMocks());

  it('shows a parent every page and Quick add', () => {
    families(coParentMembership());

    renderShell();

    for (const label of ['Dashboard', 'Calendar', 'Messages', 'Expenses', 'Documents', 'Contacts', 'Settings']) {
      expect(screen.getByRole('button', { name: label })).toBeInTheDocument();
    }
    expect(screen.getAllByText('Quick add').length).toBeGreaterThan(0);
    expect(apiHooks.useExpenseSummary).toHaveBeenCalledWith('fam');
    expect(screen.getByText('Parent')).toBeInTheDocument();
  });

  it('labels a viewer as a family viewer, not a parent', () => {
    families(viewerMembership());

    renderShell();

    expect(screen.getByText('Family viewer')).toBeInTheDocument();
    expect(screen.queryByText('Parent')).not.toBeInTheDocument();
  });

  it('shows a viewer only what they can read, and never asks for expenses or school letters', () => {
    families(viewerMembership());

    renderShell();

    for (const label of ['Dashboard', 'Calendar', 'Contacts', 'Settings']) {
      expect(screen.getByRole('button', { name: label })).toBeInTheDocument();
    }
    for (const label of ['Messages', 'Expenses', 'Documents']) {
      expect(screen.queryByRole('button', { name: label })).not.toBeInTheDocument();
    }
    expect(screen.queryByText('Quick add')).not.toBeInTheDocument();
    vi.mocked(apiHooks.useExpenseSummary).mock.calls.forEach(([familyId]) => expect(familyId).toBeUndefined());
    vi.mocked(apiHooks.useSchoolOffers).mock.calls.forEach(([familyId]) => expect(familyId).toBeUndefined());
    vi.mocked(apiHooks.useDocuments).mock.calls.forEach(([familyId]) => expect(familyId).toBeUndefined());
  });

  it('shows a viewer with the shared documents grant Documents once something is shared', () => {
    families(viewerMembership({ sharedDocuments: true }));
    const { unmount } = renderShell();
    expect(screen.queryByRole('button', { name: 'Documents' })).not.toBeInTheDocument();
    unmount();

    vi.mocked(apiHooks.useDocuments).mockReturnValue({ data: [{ id: 'passport' }] } as never);
    renderShell();
    expect(screen.getByRole('button', { name: 'Documents' })).toBeInTheDocument();
  });

  it('shows Learning once a child is linked to the learning game', () => {
    families(viewerMembership());
    const { rerender } = renderShell();
    expect(screen.queryByRole('button', { name: 'Learning' })).not.toBeInTheDocument();

    vi.mocked(apiHooks.useLearning).mockReturnValue({ data: { children: [{}] } } as never);
    rerender(
      <ShellWithBadges navigationItems={NAV} user={{ name: 'Pat Morgan' }}>
        <p>Content</p>
      </ShellWithBadges>,
    );
    expect(screen.getByRole('button', { name: 'Learning' })).toBeInTheDocument();
    expect(apiHooks.useLearning).toHaveBeenCalledWith('fam');
  });
});
