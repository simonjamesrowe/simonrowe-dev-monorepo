import { useState } from 'react';
import { useNavigate } from 'react-router-dom';

import { useLeaveFamily } from '../../hooks/api';
import type { Family } from '../../lib/api/client';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import { useToast } from '../ui/ToastProvider';

import { viewerAccessSummary } from './viewerAccess';

/** A family viewer stepping away from a family they view. Nothing of theirs is kept there. */
export function LeaveFamily({ family }: { family: Family }) {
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
    <section className="cp-settings__card" aria-labelledby="leave-family-title">
      <header className="cp-settings__card-head">
        <h3 id="leave-family-title" className="cp-settings__card-title">
          {family.name}
        </h3>
      </header>
      <div className="cp-settings__form">
        <p className="cp-settings__intro">
          {viewerAccessSummary(family)} Leaving removes your access; a parent would have to invite you
          again.
        </p>
        {error && (
          <p className="cp-settings__error" role="alert">
            {error}
          </p>
        )}
        <div className="cp-settings__actions">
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
      </div>
    </section>
  );
}
