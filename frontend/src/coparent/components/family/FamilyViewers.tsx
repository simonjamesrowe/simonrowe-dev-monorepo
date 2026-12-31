import { useCallback, useState } from 'react';

import {
  fetchInvitationLink,
  useCancelInvitation,
  useCreateInvitation,
  useInvitations,
  useRemoveViewer,
  useResendInvitation,
  useUpdateViewer,
  useViewers,
} from '../../hooks/api';
import type { FamilyViewer, Invitation, ViewerGrants } from '../../lib/api/client';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import { useToast } from '../ui/ToastProvider';

import { useCopyInviteLink } from './copyInviteLink';
import { InviteLinkFeedback } from './InviteLinkFeedback';

const RELATIONSHIP_MAX = 40;
const NAME_MAX = 100;
const NO_GRANTS: ViewerGrants = { medicalNotes: false, sharedDocuments: false };

const GRANT_TEXT: Record<keyof ViewerGrants, { label: string; hint: string }> = {
  medicalNotes: {
    label: 'Medical notes',
    hint: "Each child's allergies and conditions, for someone looking after them.",
  },
  sharedDocuments: {
    label: 'Shared documents',
    hint: 'Documents a parent has marked "Share with family viewers", such as a passport for a holiday.',
  },
};

function GrantChecks({
  idPrefix,
  grants,
  onChange,
  disabled,
}: {
  idPrefix: string;
  grants: ViewerGrants;
  onChange: (grants: ViewerGrants) => void;
  disabled?: boolean;
}) {
  return (
    <div className="viewer-settings__grants">
      {(Object.keys(GRANT_TEXT) as (keyof ViewerGrants)[]).map((key) => (
        <label key={key} htmlFor={`${idPrefix}-${key}`} className="cp-check">
          <input
            id={`${idPrefix}-${key}`}
            type="checkbox"
            aria-describedby={`${idPrefix}-${key}-hint`}
            checked={grants[key]}
            disabled={disabled}
            onChange={(event) => onChange({ ...grants, [key]: event.target.checked })}
          />
          <span>
            <span className="cp-check__label">{GRANT_TEXT[key].label}</span>
            <span id={`${idPrefix}-${key}-hint`} className="cp-check__hint">
              {GRANT_TEXT[key].hint}
            </span>
          </span>
        </label>
      ))}
    </div>
  );
}

/** Resend, copy link and cancel for a viewer who has not accepted yet. */
function PendingViewerInvite({ familyId, invitation }: { familyId: string; invitation: Invitation }) {
  const resend = useResendInvitation();
  const cancel = useCancelInvitation();
  const { showToast } = useToast();
  const getLink = useCallback(() => fetchInvitationLink(invitation.id), [invitation.id]);
  const { copy, pending, state, dismiss } = useCopyInviteLink(getLink);

  const run = async (action: () => Promise<unknown>, success: string) => {
    try {
      await action();
      showToast({ variant: 'success', title: success });
    } catch (error) {
      showToast({ variant: 'error', title: 'That did not work', description: apiErrorMessage(error, 'Try again.') });
    }
  };

  return (
    <div className="viewer-settings__invite">
      <div className="viewer-settings__actions">
        <button
          type="button"
          className="cp-button cp-button--secondary cp-button--sm"
          disabled={resend.isPending}
          onClick={() => void run(() => resend.mutateAsync({ id: invitation.id, familyId }), 'Invitation resent')}
        >
          Resend invitation
        </button>
        <button
          type="button"
          className="cp-button cp-button--secondary cp-button--sm"
          disabled={pending}
          onClick={() => void copy()}
        >
          {pending ? 'Copying…' : 'Copy invite link'}
        </button>
        <button
          type="button"
          className="cp-button cp-button--danger cp-button--sm"
          disabled={cancel.isPending}
          onClick={() => void run(() => cancel.mutateAsync({ id: invitation.id, familyId }), 'Invitation cancelled')}
        >
          Cancel invitation
        </button>
      </div>
      <InviteLinkFeedback state={state} onDismiss={dismiss} />
    </div>
  );
}

function ViewerRow({
  familyId,
  viewer,
  invitation,
}: {
  familyId: string;
  viewer: FamilyViewer;
  invitation: Invitation | undefined;
}) {
  const update = useUpdateViewer();
  const remove = useRemoveViewer();
  const { showToast } = useToast();
  const [relationship, setRelationship] = useState(viewer.relationship ?? '');
  const [grants, setGrants] = useState<ViewerGrants>(viewer.grants ?? NO_GRANTS);
  const [confirmingRemove, setConfirmingRemove] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const saved = viewer.grants ?? NO_GRANTS;
  const dirty =
    relationship.trim() !== (viewer.relationship ?? '') ||
    grants.medicalNotes !== saved.medicalNotes ||
    grants.sharedDocuments !== saved.sharedDocuments;

  const save = async () => {
    setError(null);
    try {
      await update.mutateAsync({
        familyId,
        viewerId: viewer.id,
        relationship: relationship.trim() || null,
        grants,
      });
      showToast({ variant: 'success', title: 'Saved', description: `${viewer.fullName}'s access is updated.` });
    } catch (failure) {
      setError(apiErrorMessage(failure, 'The changes could not be saved. Try again.'));
    }
  };

  const removeViewer = async () => {
    if (!confirmingRemove) {
      setConfirmingRemove(true);
      return;
    }
    setError(null);
    try {
      await remove.mutateAsync({ familyId, viewerId: viewer.id });
      showToast({ variant: 'success', title: 'Removed', description: `${viewer.fullName} can no longer see the family.` });
    } catch (failure) {
      setError(apiErrorMessage(failure, 'They could not be removed. Try again.'));
      setConfirmingRemove(false);
    }
  };

  const fieldId = `viewer-${viewer.id}`;
  return (
    <li className="viewer-settings__row">
      <div className="viewer-settings__who">
        <div>
          <strong>{viewer.fullName}</strong>
          {viewer.relationship && <span className="viewer-settings__relationship"> · {viewer.relationship}</span>}
          <p className="viewer-settings__email">{viewer.email}</p>
        </div>
        <span className={`viewer-settings__status viewer-settings__status--${viewer.status}`}>
          {viewer.status === 'active' ? 'Can view' : 'Invited'}
        </span>
      </div>

      <div className="document-field">
        <label htmlFor={`${fieldId}-relationship`}>Relationship (optional)</label>
        <input
          id={`${fieldId}-relationship`}
          type="text"
          maxLength={RELATIONSHIP_MAX}
          value={relationship}
          placeholder="e.g. Grandma"
          onChange={(event) => setRelationship(event.target.value)}
        />
      </div>
      <GrantChecks idPrefix={fieldId} grants={grants} onChange={setGrants} disabled={update.isPending} />

      {error && (
        <p className="viewer-settings__error" role="alert">
          {error}
        </p>
      )}

      <div className="viewer-settings__actions">
        <button
          type="button"
          className="cp-button cp-button--primary cp-button--sm"
          disabled={!dirty || update.isPending}
          onClick={() => void save()}
        >
          {update.isPending ? 'Saving…' : 'Save changes'}
        </button>
        {viewer.status === 'active' && (
          <button
            type="button"
            className={`cp-button cp-button--sm ${confirmingRemove ? 'cp-button--danger-solid' : 'cp-button--danger'}`}
            disabled={remove.isPending}
            onBlur={() => setConfirmingRemove(false)}
            onClick={() => void removeViewer()}
          >
            {confirmingRemove ? `Remove ${viewer.fullName}?` : 'Remove'}
          </button>
        )}
      </div>

      {viewer.status === 'invited' && invitation && (
        <PendingViewerInvite familyId={familyId} invitation={invitation} />
      )}
    </li>
  );
}

function InviteViewerForm({ familyId }: { familyId: string }) {
  const create = useCreateInvitation();
  const { showToast } = useToast();
  const [email, setEmail] = useState('');
  const [name, setName] = useState('');
  const [relationship, setRelationship] = useState('');
  const [grants, setGrants] = useState<ViewerGrants>(NO_GRANTS);
  const [error, setError] = useState<string | null>(null);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    const address = email.trim();
    if (!address) return;
    setError(null);
    try {
      await create.mutateAsync({
        familyId,
        email: address,
        role: 'viewer',
        name: name.trim() || undefined,
        relationship: relationship.trim() || undefined,
        grants,
      });
      showToast({ variant: 'success', title: 'Invitation sent', description: `${address} can view the family once they accept.` });
      setEmail('');
      setName('');
      setRelationship('');
      setGrants(NO_GRANTS);
    } catch (failure) {
      setError(apiErrorMessage(failure, 'The invitation could not be sent. Try again.'));
    }
  };

  return (
    <form className="viewer-settings__form" onSubmit={(event) => void submit(event)} aria-label="Invite a family viewer">
      <div className="viewer-settings__fields">
        <div className="document-field">
          <label htmlFor="viewer-invite-email">Email</label>
          <input
            id="viewer-invite-email"
            type="email"
            required
            value={email}
            placeholder="grandma@example.com"
            onChange={(event) => setEmail(event.target.value)}
          />
        </div>
        <div className="document-field">
          <label htmlFor="viewer-invite-name">Their name (optional)</label>
          <input
            id="viewer-invite-name"
            type="text"
            maxLength={NAME_MAX}
            value={name}
            onChange={(event) => setName(event.target.value)}
          />
        </div>
        <div className="document-field">
          <label htmlFor="viewer-invite-relationship">Relationship (optional)</label>
          <input
            id="viewer-invite-relationship"
            type="text"
            maxLength={RELATIONSHIP_MAX}
            value={relationship}
            placeholder="e.g. Grandma"
            onChange={(event) => setRelationship(event.target.value)}
          />
        </div>
      </div>
      <GrantChecks idPrefix="viewer-invite" grants={grants} onChange={setGrants} />
      {error && (
        <p className="viewer-settings__error" role="alert">
          {error}
        </p>
      )}
      <div className="viewer-settings__actions">
        <button type="submit" className="cp-button cp-button--primary" disabled={!email.trim() || create.isPending}>
          {create.isPending ? 'Sending…' : 'Send invitation'}
        </button>
      </div>
    </form>
  );
}

/**
 * Who outside the couple can view the family, and what else they can see. Any parent manages
 * viewers (spec §2); co-parent invitations sit beside this on Settings → People.
 */
export function FamilyViewers({ familyId, canReadInvitations }: { familyId: string; canReadInvitations: boolean }) {
  const viewers = useViewers(familyId);
  const invitations = useInvitations(canReadInvitations ? familyId : undefined);
  const pendingFor = (viewer: FamilyViewer) =>
    (invitations.data ?? []).find(
      (invitation) =>
        invitation.role === 'viewer' &&
        invitation.status === 'pending' &&
        invitation.email.toLowerCase() === viewer.email.toLowerCase(),
    );
  const list = viewers.data ?? [];

  return (
    <section className="viewer-settings" aria-labelledby="viewer-settings-title">
      <h2 id="viewer-settings-title" className="viewer-settings__title">
        Family viewers
      </h2>
      <p className="viewer-settings__intro">
        Let someone like a grandparent or a regular babysitter see who has the children, what is coming
        up and who to call, and how the children are getting on in the learning game if it&apos;s
        linked. Viewers can never change anything, and never see expenses or messages.
      </p>

      <InviteViewerForm familyId={familyId} />

      {viewers.isLoading ? (
        <p className="viewer-settings__muted">Loading viewers…</p>
      ) : viewers.isError ? (
        <p className="viewer-settings__error" role="alert">
          The viewers could not be loaded. Reload the page to try again.
        </p>
      ) : list.length === 0 ? (
        <p className="viewer-settings__muted">Nobody else can view the family yet.</p>
      ) : (
        <ul className="viewer-settings__list" aria-label="Family viewers">
          {list.map((viewer) => (
            <ViewerRow
              // A fresh row after a save starts its fields from what was saved.
              key={`${viewer.id}-${viewer.relationship ?? ''}-${viewer.grants?.medicalNotes}-${viewer.grants?.sharedDocuments}`}
              familyId={familyId}
              viewer={viewer}
              invitation={pendingFor(viewer)}
            />
          ))}
        </ul>
      )}
    </section>
  );
}
