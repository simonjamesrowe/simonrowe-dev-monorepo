import { useAuth0 } from '@auth0/auth0-react';
import { useQuery } from '@tanstack/react-query';
import { Check, ExternalLink, Fingerprint, LogIn, Mail, MailCheck, UserPlus } from 'lucide-react';
import { useEffect, useRef, useState, useSyncExternalStore, type ReactNode } from 'react';
import { Link, useNavigate } from 'react-router-dom';

import { track } from '../../analytics/analytics';
import { OpenInBrowserActions } from '../components/invitations/OpenInBrowserActions';
import { useAcceptInvitation, type AcceptedInvitation } from '../hooks/api/useInvitations';
import { apiErrorMessage } from '../lib/api/errorMessage';
import { FRESH_SIGN_IN } from '../lib/auth/freshSignIn';
import { browserName, isInAppBrowser, isIos } from '../lib/invitations/inAppBrowser';
import {
  fetchInvitationPreview,
  type InvitationPreview,
  type PreviewResult,
} from '../lib/invitations/invitationPreview';
import {
  acceptLink,
  clearPendingInvite,
  pendingInviteToken,
  savePendingInvite,
  tokenFromFragment,
} from '../lib/invitations/pendingInvite';
import { errorCode } from '../lib/passkey/passkeyApi';
import { getUnlockToken, subscribeUnlock } from '../lib/passkey/unlock';

const RETURN_TO = '/invitations/accept';

type Outcome =
  | { kind: 'joined'; data: AcceptedInvitation }
  | { kind: 'sign-in-again' }
  | { kind: 'verify-email' }
  | { kind: 'wrong-account' }
  | { kind: 'dead'; message: string }
  | { kind: 'failed'; message: string };

/**
 * Where an invitation email's link lands, and the whole of joining a family.
 *
 * Before sign-in it explains, from the invitation itself, who is inviting whom and what to do:
 * create an account with the invited address (prefilled at Auth0), then Face ID. Signing in
 * comes back here, and joining happens here, before the passkey lock: a person who cannot add a
 * passkey in this browser has still joined, and is told how to finish in Safari or Chrome.
 *
 * Deliberately outside `PasskeyGate` (App.tsx). The server lets the accept request through the
 * lock only with an unlock or proof of a sign-in moments ago (`JoinProof`).
 */
const AcceptInvitePage = () => {
  const [token] = useState<string | null>(() => {
    const fromLink = tokenFromFragment(window.location.hash);
    if (fromLink) {
      savePendingInvite(fromLink);
      // Out of the address bar, so it is not shared by copying the address or in a screenshot.
      window.history.replaceState(window.history.state, '', window.location.pathname);
      return fromLink;
    }
    return pendingInviteToken();
  });
  const navigate = useNavigate();
  const { isAuthenticated, isLoading, loginWithRedirect, getIdTokenClaims, user } = useAuth0();
  const unlocked = useSyncExternalStore(subscribeUnlock, getUnlockToken) !== null;
  const signedIn = isAuthenticated || unlocked;
  const acceptInvitation = useAcceptInvitation();
  const [outcome, setOutcome] = useState<Outcome | null>(null);
  const [continueHere, setContinueHere] = useState(false);
  const inApp = isInAppBrowser();
  // Which attempt has been sent: "Try again" bumps `attempt`, and each number is sent once.
  const [attempt, setAttempt] = useState(0);
  const sent = useRef(-1);

  const preview = useQuery<PreviewResult>({
    queryKey: ['invitation-preview', token],
    queryFn: () => fetchInvitationPreview(token!),
    enabled: Boolean(token),
    retry: false,
    staleTime: Infinity,
  });
  const invitation = preview.data?.kind === 'found' ? preview.data.preview : null;

  useEffect(() => {
    if (token) track('Invite Opened', { inAppBrowser: inApp });
  }, [token, inApp]);

  // A link that cannot work any more is forgotten, so it never pulls anyone back here.
  useEffect(() => {
    if (preview.data?.kind === 'not-found') clearPendingInvite();
    if (invitation && invitation.status !== 'pending' && !signedIn) clearPendingInvite();
  }, [preview.data, invitation, signedIn]);

  useEffect(() => {
    if (!token || isLoading || !signedIn || sent.current === attempt) return;
    sent.current = attempt;
    void (async () => {
      let idToken: string | undefined;
      try {
        idToken = isAuthenticated ? (await getIdTokenClaims())?.__raw : undefined;
      } catch {
        idToken = undefined;
      }
      acceptInvitation.mutate(
        { token, idToken },
        {
          onSuccess: (data) => {
            clearPendingInvite();
            setOutcome({ kind: 'joined', data });
          },
          onError: (error) => setOutcome(describeFailure(error, user?.email_verified === false)),
        },
      );
    })();
  }, [token, isLoading, signedIn, isAuthenticated, getIdTokenClaims, acceptInvitation, attempt, user]);

  const signIn = (signup: boolean, email?: string) =>
    loginWithRedirect({
      authorizationParams: {
        // Fresh, so joining and then adding Face ID need no second sign-in.
        ...FRESH_SIGN_IN,
        ...(signup ? { screen_hint: 'signup' } : { prompt: 'login' }),
        ...(email ? { login_hint: email } : {}),
      },
      appState: { returnTo: RETURN_TO },
    });

  if (!token) {
    return (
      <JoinCard title="We couldn't find your invitation" icon={<Mail aria-hidden="true" />}>
        <p className="coparent-join__text">
          Open the link in your invitation email again. If you have already made your CoParent
          account with the address the invitation was sent to, sign in: your invitation will be
          waiting.
        </p>
        <div className="coparent-join__actions">
          <button type="button" className="coparent-join__button" onClick={() => void signIn(false)}>
            <LogIn aria-hidden="true" /> Sign in
          </button>
        </div>
      </JoinCard>
    );
  }

  if (outcome?.kind === 'joined') {
    return <Joined data={outcome.data} inApp={inApp} onContinue={() => navigate('/dashboard', { replace: true })} />;
  }

  if (isLoading || (signedIn && !outcome) || (!signedIn && preview.isPending)) {
    return (
      <main className="coparent-join" aria-busy="true">
        <p className="coparent-join__busy">
          {signedIn ? 'Joining the family…' : 'Opening your invitation…'}
        </p>
      </main>
    );
  }

  if (outcome) {
    return (
      <Failure
        outcome={outcome}
        invitation={invitation}
        signedInAs={user?.email}
        onSignIn={(email) => void signIn(false, email)}
        onRetry={() => {
          setOutcome(null);
          setAttempt((n) => n + 1);
        }}
        onOpen={() => navigate('/dashboard', { replace: true })}
        onAbandon={() => {
          // Kept for a wrong-account sign-in until now, so a retry with the right one still
          // works; forgotten here, or every later sign-in on this device would come back.
          clearPendingInvite();
          navigate('/dashboard', { replace: true });
        }}
      />
    );
  }

  // Not signed in from here on.
  if (preview.data?.kind === 'not-found') {
    return (
      <JoinCard title="This invitation link no longer works" icon={<Mail aria-hidden="true" />}>
        <p className="coparent-join__text">
          A newer invitation email replaces the link in an older one, so check for the latest
          email and use its button. If you have already joined, or the invitation was sent again,
          sign in with the address it was sent to: any invitation waiting for you will be there.
        </p>
        <div className="coparent-join__actions">
          <button type="button" className="coparent-join__button" onClick={() => void signIn(false)}>
            <LogIn aria-hidden="true" /> Sign in
          </button>
        </div>
      </JoinCard>
    );
  }

  if (invitation && invitation.status !== 'pending') {
    return <Settled invitation={invitation} onSignIn={() => void signIn(false)} />;
  }

  if (inApp && !continueHere) {
    return (
      <OpenInBrowser
        heading={invitation ? headline(invitation) : 'You have been invited to CoParent'}
        link={acceptLink(window.location.origin, token)}
        onContinueHere={() => setContinueHere(true)}
      />
    );
  }

  return (
    <Landing
      invitation={invitation}
      onCreate={() => void signIn(true, invitation?.email)}
      onSignIn={() => void signIn(false, invitation?.email)}
    />
  );
};

function describeFailure(error: unknown, emailUnverified: boolean): Outcome {
  const code = errorCode(error);
  const status = (error as { response?: { status?: number } } | null)?.response?.status;
  // A new email and password account: the server only believes a verified address, so it answers
  // 401 until the link in Auth0's email is pressed. Signing in again would change nothing.
  if (emailUnverified && status === 401) return { kind: 'verify-email' };
  if (code === 'sign_in_again' || status === 401) return { kind: 'sign-in-again' };
  if (status === 403) return { kind: 'wrong-account' };
  // Locked or rate limited say nothing about the invitation itself, so it is kept for a retry.
  if (status !== undefined && status >= 400 && status < 500 && status !== 423 && status !== 429) {
    // Expired, superseded, already used: retrying cannot change the answer.
    clearPendingInvite();
    return {
      kind: 'dead',
      message: apiErrorMessage(error, 'This invitation can no longer be accepted.'),
    };
  }
  return {
    kind: 'failed',
    message: 'CoParent could not be reached. Check your connection and try again.',
  };
}

function headline(invitation: InvitationPreview): string {
  const who = invitation.invitedBy?.trim() || 'A parent';
  return `${who} has invited you to join ${invitation.familyName}`;
}

function firstName(name: string | null | undefined, fallback: string): string {
  const trimmed = name?.trim();
  return trimmed ? trimmed.split(/\s+/)[0] : fallback;
}

function roleLine(invitation: InvitationPreview): string {
  const who = firstName(invitation.invitedBy, 'the other parent');
  return invitation.role === 'viewer'
    ? `You are invited as a family viewer: you can see what the parents share with you, and change nothing.`
    : `You are invited as a parent: you will see and add to the calendar, expenses, documents and messages, just as ${who} does.`;
}

function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('en-GB', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
  });
}

function JoinCard({
  title,
  icon,
  children,
}: {
  title: string;
  icon?: ReactNode;
  children: ReactNode;
}) {
  return (
    <main className="coparent-join">
      <div className="coparent-join__card">
        <p className="coparent-join__brand">CoParent</p>
        {icon && <div className="coparent-join__icon">{icon}</div>}
        <h1 className="coparent-join__title">{title}</h1>
        {children}
        <Link to="/help" className="coparent-join__link">
          Stuck? Watch how to join, or read the answers
        </Link>
      </div>
    </main>
  );
}

function Landing({
  invitation,
  onCreate,
  onSignIn,
}: {
  invitation: InvitationPreview | null;
  onCreate: () => void;
  onSignIn: () => void;
}) {
  return (
    <JoinCard title={invitation ? headline(invitation) : 'You have been invited to CoParent'}>
      {invitation && <p className="coparent-join__text">{roleLine(invitation)}</p>}
      <p className="coparent-join__text">
        CoParent keeps the children&apos;s calendar, expenses, documents and messages in one place
        for the family. You need your own account to open it, which takes about two minutes:
      </p>
      <ol className="coparent-join__steps">
        <li>
          <strong>Create your CoParent account</strong>
          {invitation ? (
            <>
              {' '}
              with <strong className="coparent-join__email">{invitation.email}</strong>. The
              invitation only works for that address.
            </>
          ) : (
            ' with the address the invitation was sent to.'
          )}
          <ul className="coparent-join__ways">
            <li>
              <strong>Continue with Google</strong> is quickest, if that is a Google account
              (every Gmail address is).
            </li>
            <li>
              Or <strong>make up a password</strong>. You&apos;ll be emailed a link to press, to
              verify your address, before you can join.
            </li>
          </ul>
        </li>
        <li>
          <strong>Turn on Face ID</strong>, your fingerprint or your phone&apos;s PIN when asked.
          From then on, that is how you open CoParent.
        </li>
        <li>
          <strong>You&apos;re in.</strong> You will see the family straight away.
        </li>
      </ol>
      <div className="coparent-join__actions">
        <button type="button" className="coparent-join__button" onClick={onCreate}>
          <UserPlus aria-hidden="true" /> Create my account
        </button>
        <button
          type="button"
          className="coparent-join__button coparent-join__button--quiet"
          onClick={onSignIn}
        >
          I already have a CoParent account
        </button>
      </div>
      <p className="coparent-join__small">
        The next page is headed &ldquo;Welcome&rdquo; and mentions &ldquo;dev-igsu3mpz&rdquo;.
        That&apos;s right: a company called Auth0 looks after signing in for CoParent.
      </p>
      {invitation && (
        <p className="coparent-join__small">
          This invitation expires on {formatDate(invitation.expiresAt)}.
        </p>
      )}
    </JoinCard>
  );
}

function OpenInBrowser({
  heading,
  link,
  onContinueHere,
}: {
  heading: string;
  link: string;
  onContinueHere: () => void;
}) {
  return (
    <JoinCard title={heading} icon={<ExternalLink aria-hidden="true" />}>
      <p className="coparent-join__text">
        <strong>First, open this page in {browserName()}.</strong> It has opened inside another
        app&apos;s browser, where CoParent can&apos;t set up Face ID or keep you signed in.
      </p>
      <OpenInBrowserActions link={link} />
      <button type="button" className="coparent-join__link" onClick={onContinueHere}>
        Continue here anyway
      </button>
    </JoinCard>
  );
}

function Joined({
  data,
  inApp,
  onContinue,
}: {
  data: AcceptedInvitation;
  inApp: boolean;
  onContinue: () => void;
}) {
  const title = `You've joined ${data.family.name}`;
  if (inApp) {
    return (
      <JoinCard title={title} icon={<Check aria-hidden="true" />}>
        <p className="coparent-join__text">
          One more step, in {browserName()}: open CoParent there, sign in, and turn on Face ID.
          This app&apos;s built-in browser can&apos;t do that part.
        </p>
        <OpenInBrowserActions link={window.location.origin} />
      </JoinCard>
    );
  }
  const standalone =
    (navigator as Navigator & { standalone?: boolean }).standalone === true ||
    window.matchMedia?.('(display-mode: standalone)').matches === true;
  return (
    <JoinCard title={title} icon={<Check aria-hidden="true" />}>
      <p className="coparent-join__text">
        Next, turn on Face ID (or your fingerprint or phone&apos;s PIN). CoParent then stays
        signed in, and asks for it each time it opens, so nobody else holding your phone can.
      </p>
      {isIos() && !standalone && (
        <p className="coparent-join__tip">
          Tip: in Safari, tap <strong>Share</strong> and then <strong>Add to Home Screen</strong>,
          and CoParent opens like an app.
        </p>
      )}
      <div className="coparent-join__actions">
        <button type="button" className="coparent-join__button" onClick={onContinue}>
          <Fingerprint aria-hidden="true" /> Continue
        </button>
      </div>
    </JoinCard>
  );
}

function Settled({
  invitation,
  onSignIn,
}: {
  invitation: InvitationPreview;
  onSignIn: () => void;
}) {
  const who = firstName(invitation.invitedBy, 'the person who invited you');
  const text =
    invitation.status === 'accepted'
      ? 'This invitation has already been accepted. Sign in to open CoParent.'
      : invitation.status === 'expired'
        ? `This invitation has expired. Ask ${who} to send a new one from CoParent.`
        : `This invitation was cancelled. Ask ${who} if they meant to.`;
  return (
    <JoinCard title={invitation.familyName} icon={<Mail aria-hidden="true" />}>
      <p className="coparent-join__text">{text}</p>
      {invitation.status === 'accepted' && (
        <div className="coparent-join__actions">
          <button type="button" className="coparent-join__button" onClick={onSignIn}>
            <LogIn aria-hidden="true" /> Sign in
          </button>
        </div>
      )}
    </JoinCard>
  );
}

function Failure({
  outcome,
  invitation,
  signedInAs,
  onSignIn,
  onRetry,
  onOpen,
  onAbandon,
}: {
  outcome: Exclude<Outcome, { kind: 'joined' }>;
  invitation: InvitationPreview | null;
  signedInAs: string | undefined;
  onSignIn: (email?: string) => void;
  onRetry: () => void;
  onOpen: () => void;
  onAbandon: () => void;
}) {
  switch (outcome.kind) {
    case 'sign-in-again':
      return (
        <JoinCard title="Confirm it's you" icon={<LogIn aria-hidden="true" />}>
          <p className="coparent-join__text">
            To join a family, CoParent needs you to have signed in in the last few minutes.
            Sign in once more and you&apos;ll come straight back here.
          </p>
          <div className="coparent-join__actions">
            <button type="button" className="coparent-join__button" onClick={() => onSignIn(invitation?.email)}>
              <LogIn aria-hidden="true" /> Sign in
            </button>
          </div>
        </JoinCard>
      );
    case 'verify-email':
      return (
        <JoinCard title="Verify your email address" icon={<MailCheck aria-hidden="true" />}>
          <p className="coparent-join__text">
            Your account is made. We&apos;ve sent an email to{' '}
            <strong className="coparent-join__email">{signedInAs ?? 'your address'}</strong> asking
            you to verify that it&apos;s yours. Press the link in it, then come back here and sign
            in. If you can&apos;t see it, look in your junk folder.
          </p>
          <div className="coparent-join__actions">
            <button type="button" className="coparent-join__button" onClick={() => onSignIn(signedInAs)}>
              <LogIn aria-hidden="true" /> I&apos;ve verified it, sign in
            </button>
          </div>
        </JoinCard>
      );
    case 'wrong-account':
      return (
        <JoinCard title="This invitation is for a different address" icon={<Mail aria-hidden="true" />}>
          <p className="coparent-join__text">
            {signedInAs ? (
              <>
                You&apos;re signed in as <strong>{signedInAs}</strong>
              </>
            ) : (
              'You are signed in with a different address'
            )}
            {invitation ? (
              <>
                , but the invitation was sent to{' '}
                <strong className="coparent-join__email">{invitation.email}</strong>. Sign in
                with that address instead (or create an account with it).
              </>
            ) : (
              '. Sign in with the address the invitation was sent to.'
            )}
          </p>
          <div className="coparent-join__actions">
            <button type="button" className="coparent-join__button" onClick={() => onSignIn(invitation?.email)}>
              <LogIn aria-hidden="true" /> Sign in with {invitation?.email ?? 'another address'}
            </button>
          </div>
          <button type="button" className="coparent-join__link" onClick={onAbandon}>
            {signedInAs ? `Not joining? Continue as ${signedInAs}` : 'Not joining? Continue to CoParent'}
          </button>
        </JoinCard>
      );
    case 'dead':
      return (
        <JoinCard title="This invitation can't be used" icon={<Mail aria-hidden="true" />}>
          <p className="coparent-join__text">
            {outcome.message.replace(/\.$/, '')}. If you were sent a newer invitation, use the link in
            that email.
          </p>
          <div className="coparent-join__actions">
            <button type="button" className="coparent-join__button" onClick={onOpen}>
              Open CoParent
            </button>
          </div>
        </JoinCard>
      );
    case 'failed':
      return (
        <JoinCard title="That didn't work" icon={<Mail aria-hidden="true" />}>
          <p className="coparent-join__text">{outcome.message}</p>
          <div className="coparent-join__actions">
            <button type="button" className="coparent-join__button" onClick={onRetry}>
              Try again
            </button>
          </div>
        </JoinCard>
      );
  }
}

export default AcceptInvitePage;
