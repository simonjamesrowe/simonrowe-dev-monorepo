import { fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { CRASH_REPORT_PATH, resetCrashReports } from '../lib/crashReport';

import { CrashBoundary } from './CrashBoundary';

const clearAuth0Cache = vi.fn();
vi.mock('../lib/auth/clearAuth0Cache', () => ({ clearAuth0Cache: () => clearAuth0Cache() }));

function Broken(): never {
  throw new TypeError("Cannot read properties of undefined (reading 'name')");
}

describe('CrashBoundary', () => {
  const fetchMock = vi.fn(() => Promise.resolve(new Response(null, { status: 204 })));
  const reload = vi.fn();

  beforeEach(() => {
    resetCrashReports();
    fetchMock.mockClear();
    reload.mockClear();
    clearAuth0Cache.mockClear();
    vi.stubGlobal('fetch', fetchMock);
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    Object.defineProperty(window, 'location', {
      configurable: true,
      value: { ...window.location, pathname: '/invitations/accept', reload },
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('renders its children when nothing throws', () => {
    render(
      <CrashBoundary>
        <p>Dashboard</p>
      </CrashBoundary>,
    );

    expect(screen.getByText('Dashboard')).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('shows what went wrong instead of a blank page, and reports it once', () => {
    render(
      <CrashBoundary>
        <Broken />
      </CrashBoundary>,
    );

    expect(screen.getByRole('alert')).toHaveTextContent('CoParent hit a problem');
    expect(screen.getByText(/reading 'name'/)).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe(CRASH_REPORT_PATH);
    const body = JSON.parse(String(init.body));
    expect(body.message).toBe("TypeError: Cannot read properties of undefined (reading 'name')");
    expect(body.path).toBe('/invitations/accept');
    expect(body.componentStack).toContain('Broken');
  });

  it('reloads, or clears the saved sign-in and reloads', () => {
    render(
      <CrashBoundary>
        <Broken />
      </CrashBoundary>,
    );

    fireEvent.click(screen.getByRole('button', { name: 'Reload' }));
    expect(reload).toHaveBeenCalledTimes(1);
    expect(clearAuth0Cache).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: 'Clear saved sign-in and reload' }));
    expect(clearAuth0Cache).toHaveBeenCalledTimes(1);
    expect(reload).toHaveBeenCalledTimes(2);
  });
});
