import { useState } from 'react';
import { useNavigate } from 'react-router-dom';

import { FamilyViewers } from '../components/family/FamilyViewers';
import { useToast } from '../components/ui/ToastProvider';
import { useLeaveFamily } from '../hooks/api';
import { membershipOf, useActiveFamily } from '../hooks/useMembership';
import type { Family } from '../lib/api/client';
import { apiErrorMessage } from '../lib/api/errorMessage';

/** What a viewer can see, in words, from their own permissions. */
function viewerAccessSummary(family: Family): string {
  const { permissions } = membershipOf(family);
  const parts = ["this family's calendar", 'contacts'];
  if (permissions.includes('CHILD_MEDICAL_READ')) parts.push("the children's medical notes");
  if (permissions.includes('DOCUMENTS_READ_SHARED')) parts.push('documents the parents share with you');
  const last = parts.pop();
  return `You can view ${parts.join(', ')} and ${last}.`;
}

/** A family viewer stepping away from a family they view. Nothing of theirs is kept there. */
function LeaveFamily({ family }: { family: Family }) {
  const leave = useLeaveFamily();
  const navigate = useNavigate();
  const { showToast } = useToast();
  const [confirming, setConfirming] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const onLeave = async () => {
    if (!confirming) {
      setConfirming(true);
      return;
    }
    setError(null);
    try {
      await leave.mutateAsync({ familyId: family.id });
      showToast({ variant: 'success', title: 'You have left', description: `You can no longer see ${family.name}.` });
      navigate('/', { replace: true });
    } catch (failure) {
      setError(apiErrorMessage(failure, 'That did not work. Try again.'));
      setConfirming(false);
    }
  };

  return (
    <section className="viewer-settings" aria-labelledby="leave-family-title">
      <h2 id="leave-family-title" className="viewer-settings__title">
        {family.name}
      </h2>
      <p className="viewer-settings__intro">
        {viewerAccessSummary(family)} Leaving removes your access; a parent would have to invite you
        again.
      </p>
      {error && (
        <p className="viewer-settings__error" role="alert">
          {error}
        </p>
      )}
      <div className="viewer-settings__actions">
        <button
          type="button"
          className={`cp-button ${confirming ? 'cp-button--danger-solid' : 'cp-button--danger'}`}
          disabled={leave.isPending}
          onBlur={() => setConfirming(false)}
          onClick={() => void onLeave()}
        >
          {confirming ? `Yes, leave ${family.name}` : 'Leave this family'}
        </button>
      </div>
    </section>
  );
}

const SettingsPage = () => {
  const { family, isLoading, can } = useActiveFamily();

  return (
    <div className="viewer-settings__page">
      <h1 className="viewer-settings__heading">Settings</h1>
      {isLoading ? (
        <p className="viewer-settings__muted">Loading…</p>
      ) : (
        <>
          {family && can('VIEWERS_MANAGE') && (
            <FamilyViewers familyId={family.id} canReadInvitations={can('INVITATIONS_READ')} />
          )}
          {family && can('FAMILY_LEAVE') && <LeaveFamily family={family} />}
          {!family && <p className="viewer-settings__muted">Set up your family to see its settings.</p>}
        </>
      )}
    </div>
  );
};

export default SettingsPage;
