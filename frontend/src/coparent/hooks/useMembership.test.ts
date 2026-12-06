import { renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { coParentMembership, familyWith, viewerMembership } from '../test/memberships';

import * as apiHooks from './api';
import { pickActiveFamily, useActiveFamily, useMembership } from './useMembership';

vi.mock('./api', () => ({ useFamilies: vi.fn() }));

const families = (data: ReturnType<typeof familyWith>[], isLoading = false) =>
  vi.mocked(apiHooks.useFamilies).mockReturnValue({ data, isLoading } as never);

describe('pickActiveFamily', () => {
  it("opens the caller's own family even when a viewed one is listed first", () => {
    const viewed = familyWith(viewerMembership(), { id: 'grandchildren' });
    const own = familyWith(coParentMembership(), { id: 'own' });

    expect(pickActiveFamily([viewed, own])?.id).toBe('own');
  });

  it('opens the viewed family for someone with no family of their own', () => {
    const viewed = familyWith(viewerMembership(), { id: 'grandchildren' });

    expect(pickActiveFamily([viewed])?.id).toBe('grandchildren');
    expect(pickActiveFamily([])).toBeUndefined();
  });
});

describe('useActiveFamily and useMembership', () => {
  beforeEach(() => vi.clearAllMocks());

  it('answers can() from the membership the server sent', () => {
    families([familyWith(viewerMembership({ medicalNotes: true }))]);

    const { result } = renderHook(() => useActiveFamily());

    expect(result.current.familyId).toBe('fam');
    expect(result.current.can('CALENDAR_READ')).toBe(true);
    expect(result.current.can('CHILD_MEDICAL_READ')).toBe(true);
    expect(result.current.can('DOCUMENTS_READ_SHARED')).toBe(false);
    expect(result.current.can('CALENDAR_EDIT')).toBe(false);
    expect(result.current.can('EXPENSES')).toBe(false);
  });

  it('reads each grant on its own, so one switched on does not imply the other', () => {
    families([familyWith(viewerMembership({ sharedDocuments: true }))]);

    const { result } = renderHook(() => useMembership('fam'));

    expect(result.current.can('DOCUMENTS_READ_SHARED')).toBe(true);
    expect(result.current.can('CHILD_MEDICAL_READ')).toBe(false);
  });

  it('grants nothing for a family the caller is not in, or while families load', () => {
    families([familyWith(coParentMembership())]);
    expect(renderHook(() => useMembership('someone-else')).result.current.can('FAMILY_READ')).toBe(false);

    families([], true);
    const { result } = renderHook(() => useActiveFamily());
    expect(result.current.isLoading).toBe(true);
    expect(result.current.can('FAMILY_READ')).toBe(false);
  });

  it('treats a family from a server without memberships as the parent it always was', () => {
    families([familyWith(undefined)]);

    const { result } = renderHook(() => useActiveFamily());

    expect(result.current.membership?.kind).toBe('parent');
    expect(result.current.can('EXPENSES')).toBe(true);
    expect(result.current.can('FAMILY_LEAVE')).toBe(false);
  });
});
