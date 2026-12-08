import { Component, type ErrorInfo, type ReactNode } from 'react';

import { clearAuth0Cache } from '../lib/auth/clearAuth0Cache';
import { describeError, reportCrash } from '../lib/crashReport';

interface CrashBoundaryProps {
  children: ReactNode;
}

interface CrashBoundaryState {
  message: string | null;
}

/**
 * Catches anything thrown while CoParent renders. Without it React unmounts the whole app and
 * leaves a white page with no explanation, which is what an iPhone showed on 2026-12-07. It wraps
 * everything, Auth0 included, so it sits outside `.coparent-app` and is styled by its own
 * `coparent-crash` classes rather than the app's utility classes.
 */
export class CrashBoundary extends Component<CrashBoundaryProps, CrashBoundaryState> {
  state: CrashBoundaryState = { message: null };

  static getDerivedStateFromError(error: unknown): CrashBoundaryState {
    return { message: describeError(error).message };
  }

  componentDidCatch(error: unknown, info: ErrorInfo): void {
    reportCrash({ ...describeError(error), componentStack: info.componentStack ?? undefined });
  }

  render() {
    if (this.state.message === null) return this.props.children;
    return <CrashScreen message={this.state.message} />;
  }
}

export function CrashScreen({ message }: { message: string }) {
  const reload = () => window.location.reload();
  const clearAndReload = () => {
    clearAuth0Cache();
    window.location.reload();
  };

  return (
    <main className="coparent-crash" role="alert">
      <div className="coparent-crash__card">
        <h1 className="coparent-crash__title">CoParent hit a problem</h1>
        <p className="coparent-crash__text">
          Something went wrong while showing this page. It has been reported. Reloading usually
          fixes it; if it keeps happening, clear the saved sign-in and sign in again.
        </p>
        <code className="coparent-crash__detail">{message}</code>
        <div className="coparent-crash__actions">
          <button type="button" className="coparent-crash__button" onClick={reload}>
            Reload
          </button>
          <button
            type="button"
            className="coparent-crash__button coparent-crash__button--quiet"
            onClick={clearAndReload}
          >
            Clear saved sign-in and reload
          </button>
        </div>
      </div>
    </main>
  );
}
