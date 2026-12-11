import { useAuth0 } from '@auth0/auth0-react';
import { LogIn, UserPlus } from 'lucide-react';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';

import { useAcceptInvitation, type MyInvitation } from '../../hooks/api/useInvitations';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import { FRESH_SIGN_IN } from '../../lib/auth/freshSignIn';
import { errorCode } from '../../lib/passkey/passkeyApi';

interface PendingInvitationsProps {
  invitations: MyInvitation[];
  onSetUpOwnFamily: () => void;
}

/**
 * Shown instead of "create your family" to someone who has signed in with an address a family
 * has invited: the invitation link was lost, opened somewhere else or never clicked, and without
 * this they would set up a second, empty family. The server checks that Auth0 has verified the
 * address (an ID token from a sign-in moments ago), so a stale session is asked to sign in again.
 */
export function PendingInvitations({ invitations, onSetUpOwnFamily }: PendingInvitationsProps) {
  const { getIdTokenClaims, loginWithRedirect } = useAuth0();
  const accept = useAcceptInvitation();
  const navigate = useNavigate();
  const [joining, setJoining] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [signInAgain, setSignInAgain] = useState(false);

  const join = async (invitation: MyInvitation) => {
    setJoining(invitation.id);
    setError(null);
    setSignInAgain(false);
    let idToken: string | undefined;
    try {
      idToken = (await getIdTokenClaims())?.__raw;
    } catch {
      idToken = undefined;
    }
    accept.mutate(
      { invitationId: invitation.id, idToken },
      {
        onSuccess: () => navigate('/dashboard', { replace: true }),
        onError: (failure) => {
          setJoining(null);
          if (errorCode(failure) === 'sign_in_again') {
            setSignInAgain(true);
          } else {
            setError(apiErrorMessage(failure, 'That invitation could not be accepted.'));
          }
        },
      },
    );
  };

  return (
    <main className="coparent-join">
      <div className="coparent-join__card">
        <p className="coparent-join__brand">CoParent</p>
        <h1 className="coparent-join__title">
          {invitations.length === 1
            ? 'You have an invitation waiting'
            : 'You have invitations waiting'}
        </h1>
        <p className="coparent-join__text">
          Join the family you were invited to, rather than setting up a new one.
        </p>
        <ul className="coparent-join__invitations">
          {invitations.map((invitation) => (
            <li key={invitation.id} className="coparent-join__invitation">
              <div>
                <p className="coparent-join__invitation-name">{invitation.familyName}</p>
                <p className="coparent-join__small">
                  {invitation.invitedBy ? `From ${invitation.invitedBy}, ` : ''}
                  {invitation.role === 'viewer' ? 'as a family viewer' : 'as a parent'}
                </p>
              </div>
              <button
                type="button"
                className="coparent-join__button"
                disabled={joining !== null}
                aria-busy={joining === invitation.id}
                onClick={() => void join(invitation)}
              >
                <UserPlus aria-hidden="true" />
                {joining === invitation.id ? 'Joining…' : `Join ${invitation.familyName}`}
              </button>
            </li>
          ))}
        </ul>
        {signInAgain && (
          <div className="coparent-join__notice" role="alert">
            <p className="coparent-join__text">
              To join, CoParent needs you to have signed in in the last few minutes. Sign in once
              more and you&apos;ll come back here.
            </p>
            <button
              type="button"
              className="coparent-join__button"
              onClick={() =>
                void loginWithRedirect({
                  authorizationParams: { ...FRESH_SIGN_IN, prompt: 'login' },
                  appState: { returnTo: '/onboarding' },
                })
              }
            >
              <LogIn aria-hidden="true" /> Sign in
            </button>
          </div>
        )}
        {error && (
          <p className="coparent-join__error" role="alert">
            {error}
          </p>
        )}
        <button type="button" className="coparent-join__link" onClick={onSetUpOwnFamily}>
          Set up my own family instead
        </button>
      </div>
    </main>
  );
}
