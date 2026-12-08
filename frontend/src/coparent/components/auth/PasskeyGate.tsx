import { useAuth0 } from '@auth0/auth0-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useRef, useState, useSyncExternalStore, type ReactNode } from 'react';

import { clearIdleActivity } from '../../lib/auth/idleActivity';
import {
  errorCode,
  fetchPasskeyStatus,
  finishRegistration,
  finishUnlock,
  startRegistration,
  startUnlock,
  type Ceremony,
  type PasskeyStatus,
} from '../../lib/passkey/passkeyApi';
import { lockApp, PASSKEY_STATUS_KEY, RELOCK_AFTER_HIDDEN_MS } from '../../lib/passkey/lock';
import { getUnlockToken, setUnlockToken, subscribeUnlock } from '../../lib/passkey/unlock';
import {
  assertionToJson,
  passkeysSupported,
  registrationToJson,
  toCreationOptions,
  toRequestOptions,
} from '../../lib/passkey/webauthn';

/** Adding a passkey needs a sign-in this recent; the server allows ten minutes. */
const FRESH_SIGN_IN_SECONDS = 9 * 60;

/**
 * CoParent's passkey lock. Signing in once keeps someone signed in for weeks; this asks for Face
 * ID (or the phone's PIN) every time the app is opened, after two minutes in the background and
 * when it has been left idle. The server refuses every CoParent request without an unlock, so
 * this screen is the way in, not the protection.
 *
 * Passes its children straight through when nobody is signed in (the page signs them in) or when
 * the lock is switched off.
 */
export function PasskeyGate({ children }: { children: ReactNode }) {
  const { isAuthenticated, logout } = useAuth0();
  const token = useSyncExternalStore(subscribeUnlock, getUnlockToken);
  const queryClient = useQueryClient();
  const [settingUp, setSettingUp] = useState(false);
  const status = useQuery({
    queryKey: PASSKEY_STATUS_KEY,
    queryFn: fetchPasskeyStatus,
    enabled: isAuthenticated,
    staleTime: Infinity,
  });

  useEffect(() => {
    let hiddenAt: number | null = null;
    const onVisibility = () => {
      if (document.visibilityState === 'hidden') {
        hiddenAt = Date.now();
        return;
      }
      if (hiddenAt !== null && Date.now() - hiddenAt > RELOCK_AFTER_HIDDEN_MS) lockApp();
      hiddenAt = null;
    };
    // A page restored from the back-forward cache was opened again, not reloaded.
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted) lockApp();
    };
    document.addEventListener('visibilitychange', onVisibility);
    window.addEventListener('pageshow', onPageShow);
    return () => {
      document.removeEventListener('visibilitychange', onVisibility);
      window.removeEventListener('pageshow', onPageShow);
    };
  }, []);

  const unlocked = useCallback(
    (next: string) => {
      setUnlockToken(next);
      setSettingUp(false);
      queryClient.setQueryData<PasskeyStatus>(PASSKEY_STATUS_KEY, (current) =>
        current ? { ...current, enrolled: true } : current,
      );
      // Anything asked for while locked was refused with 423; ask again now.
      void queryClient.invalidateQueries({
        predicate: (query) => query.queryKey[0] !== PASSKEY_STATUS_KEY[0],
      });
    },
    [queryClient],
  );

  const signOut = useCallback(() => {
    clearIdleActivity();
    void logout({ logoutParams: { returnTo: window.location.origin } });
  }, [logout]);

  if (!isAuthenticated) return <>{children}</>;
  if (status.isPending) return <LockCard title="Opening CoParent" text="One moment." />;
  if (status.isError) {
    return (
      <LockCard title="CoParent could not start" text="Check your connection and try again.">
        <button type="button" className="coparent-lock__button" onClick={() => void status.refetch()}>
          Try again
        </button>
      </LockCard>
    );
  }
  if (!status.data.required || token) return <>{children}</>;
  if (!status.data.enrolled || settingUp) {
    return (
      <SetupScreen
        onUnlocked={unlocked}
        onSignOut={signOut}
        onBack={status.data.enrolled ? () => setSettingUp(false) : undefined}
      />
    );
  }
  return (
    <LockScreen onUnlocked={unlocked} onSignOut={signOut} onSetUp={() => setSettingUp(true)} />
  );
}

interface LockCardProps {
  title: string;
  text: string;
  error?: string | null;
  children?: ReactNode;
}

function LockCard({ title, text, error, children }: LockCardProps) {
  return (
    <main className="coparent-lock">
      <div className="coparent-lock__card">
        <h1 className="coparent-lock__title">{title}</h1>
        <p className="coparent-lock__text">{text}</p>
        {error && (
          <p className="coparent-lock__error" role="alert">
            {error}
          </p>
        )}
        {children && <div className="coparent-lock__actions">{children}</div>}
      </div>
    </main>
  );
}

function describe(error: unknown, action: string): string {
  if (error instanceof DOMException && error.name === 'NotAllowedError') {
    return `${action} was cancelled or timed out. Try again.`;
  }
  if (errorCode(error) === 'passkey_failed') return 'That passkey could not be checked. Try again.';
  return 'Something went wrong. Check your connection and try again.';
}

interface LockScreenProps {
  onUnlocked: (token: string) => void;
  onSignOut: () => void;
  onSetUp: () => void;
}

function LockScreen({ onUnlocked, onSignOut, onSetUp }: LockScreenProps) {
  const [ceremony, setCeremony] = useState<Ceremony | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const mounted = useRef(true);

  const prepare = useCallback(async (): Promise<Ceremony | null> => {
    try {
      const next = await startUnlock();
      if (mounted.current) setCeremony(next);
      return next;
    } catch (failure) {
      if (errorCode(failure) === 'no_passkey') onSetUp();
      else if (mounted.current) setError(describe(failure, 'Unlocking'));
      return null;
    }
  }, [onSetUp]);

  const attempt = useCallback(
    async (current: Ceremony, automatic: boolean) => {
      setBusy(true);
      setError(null);
      try {
        const credential = (await navigator.credentials.get(
          toRequestOptions(current.options),
        )) as PublicKeyCredential | null;
        if (!credential) throw new DOMException('No passkey', 'NotAllowedError');
        onUnlocked(await finishUnlock(current.requestId, assertionToJson(credential)));
      } catch (failure) {
        // Asking without a tap is refused on iPhones; the button is there for that.
        const quiet = automatic && failure instanceof DOMException;
        if (!quiet && mounted.current) setError(describe(failure, 'Face ID'));
        if (mounted.current) {
          setCeremony(null);
          void prepare();
        }
      } finally {
        if (mounted.current) setBusy(false);
      }
    },
    [onUnlocked, prepare],
  );

  useEffect(() => {
    mounted.current = true;
    let cancelled = false;
    void prepare().then((first) => {
      // Ask straight away where the browser allows it, so opening the app goes straight to
      // Face ID; the options are fetched before any tap because Safari only lets a tap start
      // a passkey if nothing slow happens in between.
      if (first && !cancelled) void attempt(first, true);
    });
    return () => {
      cancelled = true;
      mounted.current = false;
    };
    // Once per lock: re-running on every callback change would ask for Face ID again.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return (
    <LockCard
      title="CoParent is locked"
      text="Unlock with Face ID, your fingerprint or your phone's PIN."
      error={error}
    >
      <button
        type="button"
        className="coparent-lock__button"
        disabled={busy || !ceremony}
        onClick={() => ceremony && void attempt(ceremony, false)}
      >
        Unlock
      </button>
      <button type="button" className="coparent-lock__button coparent-lock__button--quiet" onClick={onSetUp}>
        Set up this device instead
      </button>
      <button type="button" className="coparent-lock__button coparent-lock__button--quiet" onClick={onSignOut}>
        Sign out
      </button>
    </LockCard>
  );
}

interface SetupScreenProps {
  onUnlocked: (token: string) => void;
  onSignOut: () => void;
  onBack?: () => void;
}

function SetupScreen({ onUnlocked, onSignOut, onBack }: SetupScreenProps) {
  const { getIdTokenClaims, loginWithRedirect } = useAuth0();
  const [ceremony, setCeremony] = useState<Ceremony | null>(null);
  const [preparing, setPreparing] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const mounted = useRef(true);
  const supported = passkeysSupported();

  /** Starts a registration if the last sign-in is recent enough; otherwise one is needed. */
  const prepare = useCallback(async () => {
    setPreparing(true);
    try {
      const claims = await getIdTokenClaims();
      const signedIn = Number(claims?.auth_time);
      const fresh =
        Number.isFinite(signedIn) && Date.now() / 1000 - signedIn < FRESH_SIGN_IN_SECONDS;
      const next = fresh && claims?.__raw ? await startRegistration(claims.__raw) : null;
      if (mounted.current) setCeremony(next);
    } catch (failure) {
      if (mounted.current) {
        setCeremony(null);
        if (errorCode(failure) !== 'sign_in_again') setError(describe(failure, 'Setting up'));
      }
    } finally {
      if (mounted.current) setPreparing(false);
    }
  }, [getIdTokenClaims]);

  useEffect(() => {
    mounted.current = true;
    if (supported) void prepare();
    return () => {
      mounted.current = false;
    };
  }, [prepare, supported]);

  const signInAgain = () =>
    loginWithRedirect({
      authorizationParams: { prompt: 'login', max_age: 0 },
      appState: { returnTo: `${window.location.pathname}${window.location.search}` },
    });

  const setUp = async () => {
    if (!ceremony) {
      await signInAgain();
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const credential = (await navigator.credentials.create(
        toCreationOptions(ceremony.options),
      )) as PublicKeyCredential | null;
      if (!credential) throw new DOMException('No passkey', 'NotAllowedError');
      onUnlocked(await finishRegistration(ceremony.requestId, registrationToJson(credential)));
    } catch (failure) {
      if (mounted.current) {
        setError(describe(failure, 'Setting up Face ID'));
        void prepare();
      }
    } finally {
      if (mounted.current) setBusy(false);
    }
  };

  if (!supported) {
    return (
      <LockCard
        title="This browser can't lock CoParent"
        text="CoParent needs Face ID, a fingerprint or a PIN to stay signed in, and this browser offers none of them. Open CoParent in Safari or Chrome on your phone."
      >
        <button type="button" className="coparent-lock__button" onClick={onSignOut}>
          Sign out
        </button>
      </LockCard>
    );
  }

  return (
    <LockCard
      title="Keep CoParent signed in"
      text={
        ceremony || preparing
          ? "Use Face ID, your fingerprint or your phone's PIN to open CoParent from now on, instead of signing in each time."
          : 'To turn this on, sign in once more. Then use Face ID, your fingerprint or your PIN to open CoParent from now on.'
      }
      error={error}
    >
      <button
        type="button"
        className="coparent-lock__button"
        disabled={busy || preparing}
        onClick={() => void setUp()}
      >
        {ceremony || preparing ? 'Set up Face ID' : 'Sign in to set up'}
      </button>
      {onBack && (
        <button type="button" className="coparent-lock__button coparent-lock__button--quiet" onClick={onBack}>
          Back
        </button>
      )}
      <button type="button" className="coparent-lock__button coparent-lock__button--quiet" onClick={onSignOut}>
        Sign out
      </button>
    </LockCard>
  );
}
