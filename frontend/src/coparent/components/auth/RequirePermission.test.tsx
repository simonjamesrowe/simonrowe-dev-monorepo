import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import * as apiHooks from '../../hooks/api';
import { coParentMembership, familyWith, viewerMembership } from '../../test/memberships';

import { RequirePermission } from './RequirePermission';

vi.mock('../../hooks/api', () => ({ useFamilies: vi.fn() }));

const families = (data: ReturnType<typeof familyWith>[]) =>
  vi.mocked(apiHooks.useFamilies).mockReturnValue({ data, isLoading: false } as never);

const visit = (path: string) =>
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/dashboard" element={<p>Dashboard</p>} />
        <Route
          path="/expenses"
          element={
            <RequirePermission permission="EXPENSES">
              <p>Expenses page</p>
            </RequirePermission>
          }
        />
        <Route
          path="/onboarding"
          element={
            <RequirePermission permission="ONBOARDING" allowWithoutFamily>
              <p>Onboarding page</p>
            </RequirePermission>
          }
        />
      </Routes>
    </MemoryRouter>,
  );

describe('RequirePermission', () => {
  beforeEach(() => vi.clearAllMocks());

  it('opens the page for a member holding the permission', () => {
    families([familyWith(coParentMembership())]);
    visit('/expenses');
    expect(screen.getByText('Expenses page')).toBeInTheDocument();
  });

  it('sends a viewer who types the address of a hidden page to the dashboard', () => {
    families([familyWith(viewerMembership())]);
    visit('/expenses');
    expect(screen.getByText('Dashboard')).toBeInTheDocument();
    expect(screen.queryByText('Expenses page')).not.toBeInTheDocument();
  });

  it('keeps onboarding open to someone with no family, and closed to a viewer', () => {
    families([]);
    const { unmount } = visit('/onboarding');
    expect(screen.getByText('Onboarding page')).toBeInTheDocument();
    unmount();

    families([familyWith(viewerMembership())]);
    visit('/onboarding');
    expect(screen.getByText('Dashboard')).toBeInTheDocument();
  });
});
