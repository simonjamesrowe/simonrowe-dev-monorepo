/**
 * Sends a CoParent page crash to the backend log (ClientErrorController), so a blank screen on
 * someone's phone leaves a trace in Loki. It never throws and never waits: the page is already
 * broken, and the report must not make it worse.
 */
export const CRASH_REPORT_PATH = '/api/coparent/client-errors';

const reported = new Set<string>();

export interface CrashDetails {
  message: string;
  stack?: string;
  componentStack?: string;
}

/** The message and stack of anything thrown, which need not be an Error. */
export function describeError(error: unknown): CrashDetails {
  if (error instanceof Error) {
    return { message: `${error.name}: ${error.message}`, stack: error.stack };
  }
  return { message: String(error) };
}

export function reportCrash(details: CrashDetails): void {
  // One report per distinct message per page load: React can render a failing tree twice.
  if (reported.has(details.message)) return;
  reported.add(details.message);
  try {
    void fetch(CRASH_REPORT_PATH, {
      method: 'POST',
      keepalive: true,
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        message: details.message.slice(0, 500),
        stack: details.stack?.slice(0, 3000),
        componentStack: details.componentStack?.slice(0, 1500),
        // The path alone: the query can hold an invitation token.
        path: window.location.pathname,
        userAgent: navigator.userAgent,
      }),
    }).catch(() => undefined);
  } catch {
    // fetch itself missing or refusing: nothing more to do.
  }
}

/** For tests: forget which messages were already sent. */
export function resetCrashReports(): void {
  reported.clear();
}
