import { useAuth0 } from '@auth0/auth0-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Fingerprint, LogIn, LogOut, Smartphone } from 'lucide-react';
import { useCallback, useEffect, useRef, useState, useSyncExternalStore, type ReactNode } from 'react';

import { clearIdleActivity } from '../../lib/auth/idleActivity';
import { browserName, isInAppBrowser } from '../../lib/invitations/inAppBrowser';
import {
  forgetPasskeyOnDevice,
  hasPasskeyOnDevice,
  rememberPasskeyOnDevice,
} from '../../lib/passkey/device';
import {
  lockApp,
  PASSKEY_STATUS_KEY,
  RELOCK_AFTER_HIDDEN_MS,
  relockApp,
} from '../../lib/passkey/lock';
import {
  errorCode,
  fetchPasskeyStatus,
  finishRegistration,
  startRegistration,
  type Ceremony,
  type PasskeyStatus,
} from '../../lib/passkey/passkeyApi';
import { getUnlockToken, setUnlockToken, subscribeUnlock } from '../../lib/passkey/unlock';
import {
  describePasskeyError,
  forgetRecentSignIn,
  signedInMomentsAgo,
  usePasskeySignIn,
} from '../../lib/passkey/usePasskeySignIn';
import {
  passkeysSupported,
  registrationToJson,
  toCreationOptions,
} from '../../lib/passkey/webauthn';
import { OpenInBrowserActions } from '../invitations/OpenInBrowserActions';

/** Adding a passkey needs a sign-in this recent; the server allows ten minutes. */
const FRESH_SIGN_IN_SECONDS = 9 * 60;

/**
 * CoParent's passkey lock, and its sign-in. The first sign-in (with Auth0) adds a passkey on the
 * device; from then on the passkey alone opens CoParent, with Face ID, a fingerprint or the
 * device's PIN or password, every time the app is opened, after two minutes in the background
 * and when it has been left idle. Auth0 is not needed again on that device: the passkey's answer
 * is the session (`PasskeySessionFilter` on the server). The server refuses every CoParent
 * request without one, so this screen is the way in, not the protection.
 *
 * Passes its children straight through when nobody is signed in and the device has no passkey
 * (the page signs them in), or when the lock is switched off.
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
      if (hiddenAt !== null && Date.now() - hiddenAt > RELOCK_AFTER_HIDDEN_MS) relockApp();
      hiddenAt = null;
    };
    // A page restored from the back-forward cache was opened again, not reloaded.
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted) relockApp();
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
      rememberPasskeyOnDevice();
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
    forgetRecentSignIn();
    lockApp();
    forgetPasskeyOnDevice();
    clearIdleActivity();
    if (isAuthenticated) {
      void logout({ logoutParams: { returnTo: window.location.origin } });
    } else {
      window.location.assign('/login');
    }
  }, [isAuthenticated, logout]);

  if (token) return <>{children}</>;
  const lockScreen = (
    <LockScreen onUnlocked={unlocked} onSignOut={signOut} onSetUp={() => setSettingUp(true)} />
  );
  if (settingUp) {
    return (
      <SetupScreen onUnlocked={unlocked} onSignOut={signOut} onBack={() => setSettingUp(false)} />
    );
  }
  if (!isAuthenticated) {
    // No Auth0 session is needed once this device has a passkey: Face ID signs straight in.
    return hasPasskeyOnDevice() ? lockScreen : <>{children}</>;
  }
  // A blank screen for the moment this takes, rather than a card that flashes up and away.
  if (status.isPending) return <main className="coparent-lock" aria-busy="true" />;
  if (status.isError) {
    return (
      <LockCard title="CoParent could not start" text="Check your connection and try again.">
        <button type="button" className="coparent-lock__button" onClick={() => void status.refetch()}>
          Try again
        </button>
      </LockCard>
    );
  }
  if (!status.data.required) return <>{children}</>;
  if (!status.data.enrolled) {
    return <SetupScreen onUnlocked={unlocked} onSignOut={signOut} />;
  }
  return lockScreen;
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

interface PanelTool {
  icon: ReactNode;
  label: string;
  onClick: () => void;
}

interface PasskeyPanelProps {
  title: string;
  hint: string;
  icon: ReactNode;
  /** The big button's accessible name: what pressing it does. */
  action: string;
  onAction: () => void;
  disabled: boolean;
  busy: boolean;
  error: string | null;
  tools: PanelTool[];
}

/**
 * The lock and setup screens: one large button that starts Face ID, Touch ID or the device's
 * PIN, and small icon buttons for everything else, so opening CoParent is a single tap.
 */
function PasskeyPanel({
  title,
  hint,
  icon,
  action,
  onAction,
  disabled,
  busy,
  error,
  tools,
}: PasskeyPanelProps) {
  return (
    <main className="coparent-lock">
      <div className="coparent-lock__panel">
        <h1 className="coparent-lock__brand">{title}</h1>
        <button
          type="button"
          className={`coparent-lock__key${busy ? ' coparent-lock__key--busy' : ''}`}
          aria-label={action}
          aria-busy={busy}
          disabled={disabled}
          onClick={onAction}
        >
          {icon}
        </button>
        <p className="coparent-lock__hint">{busy ? 'Checking…' : hint}</p>
        {error && (
          <p className="coparent-lock__error" role="alert">
            {error}
          </p>
        )}
        <nav className="coparent-lock__tools" aria-label="Other options">
          {tools.map((tool) => (
            <button key={tool.label} type="button" className="coparent-lock__tool" onClick={tool.onClick}>
              {tool.icon}
              <span>{tool.label}</span>
            </button>
          ))}
        </nav>
      </div>
    </main>
  );
}

interface LockScreenProps {
  onUnlocked: (token: string) => void;
  onSignOut: () => void;
  onSetUp: () => void;
}

function LockScreen({ onUnlocked, onSignOut, onSetUp }: LockScreenProps) {
  const { busy, error, ready, prepare, attempt, start } = usePasskeySignIn(onUnlocked);

  useEffect(() => {
    let cancelled = false;
    let asked = false;
    const ask = () => {
      // Locked while in the background: nobody is there to answer, so wait until they are back.
      if (asked || document.visibilityState === 'hidden') return;
      asked = true;
      void prepare().then((first) => {
        // Ask straight away where the browser allows it, so opening the app goes straight to
        // Face ID; the options are fetched before any tap because Safari only lets a tap start
        // a passkey if nothing slow happens in between.
        if (first && !cancelled && !signedInMomentsAgo()) void attempt(first, true);
      });
    };
    ask();
    document.addEventListener('visibilitychange', ask);
    return () => {
      cancelled = true;
      document.removeEventListener('visibilitychange', ask);
    };
    // Once per lock: re-running on every callback change would ask for Face ID again.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return (
    <PasskeyPanel
      title="CoParent"
      hint="Tap to unlock"
      icon={<Fingerprint aria-hidden="true" strokeWidth={1.5} />}
      action="Unlock"
      onAction={start}
      disabled={!ready}
      busy={busy}
      error={error}
      tools={[
        { icon: <Smartphone aria-hidden="true" />, label: 'New device', onClick: onSetUp },
        { icon: <LogOut aria-hidden="true" />, label: 'Sign out', onClick: onSignOut },
      ]}
    />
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
  // An app's built-in browser (Gmail, the Google app) usually reports passkey support and then
  // refuses to make one, so it is sent to a real browser rather than offered a button that fails.
  const inApp = isInAppBrowser();
  const supported = passkeysSupported() && !inApp;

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
        if (errorCode(failure) !== 'sign_in_again') setError(describePasskeyError(failure, 'Setting up'));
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

  const setUp = async (current: Ceremony | null, automatic: boolean) => {
    if (!current) {
      await signInAgain();
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const credential = (await navigator.credentials.create(
        toCreationOptions(current.options),
      )) as PublicKeyCredential | null;
      if (!credential) throw new DOMException('No passkey', 'NotAllowedError');
      onUnlocked(await finishRegistration(current.requestId, registrationToJson(credential)));
    } catch (failure) {
      if (mounted.current) {
        // Safari needs a tap before it shows the passkey sheet; the big button is there for it.
        const quiet = automatic && failure instanceof DOMException;
        if (!quiet) setError(describePasskeyError(failure, 'Setting up Face ID'));
        void prepare();
      }
    } finally {
      if (mounted.current) setBusy(false);
    }
  };

  // Straight after the first sign-in, offer the passkey without waiting for a tap where the
  // browser allows it, so signing in and setting up feel like one step. Once only.
  const offered = useRef(false);
  useEffect(() => {
    if (ceremony && !offered.current) {
      offered.current = true;
      void setUp(ceremony, true);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ceremony]);

  if (inApp) {
    return (
      <LockCard
        title={`Open CoParent in ${browserName()}`}
        text={`To keep you signed in, CoParent uses Face ID, a fingerprint or your phone's PIN, and this app's built-in browser can't. Open CoParent in ${browserName()}, sign in, and turn it on there.`}
      >
        <OpenInBrowserActions link={window.location.origin} />
        <button
          type="button"
          className="coparent-lock__button coparent-lock__button--quiet"
          onClick={onSignOut}
        >
          Sign out
        </button>
      </LockCard>
    );
  }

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

  const ready = Boolean(ceremony) || preparing;
  return (
    <PasskeyPanel
      title="Keep CoParent signed in"
      hint={
        ready
          ? 'Tap to use Face ID, Touch ID or your device PIN from now on'
          : 'Sign in once more to turn this on'
      }
      icon={
        ready ? (
          <Fingerprint aria-hidden="true" strokeWidth={1.5} />
        ) : (
          <LogIn aria-hidden="true" strokeWidth={1.5} />
        )
      }
      action={ready ? 'Set up Face ID' : 'Sign in to set up'}
      onAction={() => void setUp(ceremony, false)}
      disabled={busy || preparing}
      busy={busy}
      error={error}
      tools={[
        ...(onBack ? [{ icon: <ArrowLeft aria-hidden="true" />, label: 'Back', onClick: onBack }] : []),
        { icon: <LogOut aria-hidden="true" />, label: 'Sign out', onClick: onSignOut },
      ]}
    />
  );
}
