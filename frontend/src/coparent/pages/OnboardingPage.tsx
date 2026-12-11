import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';

import { PendingInvitations } from '../components/invitations/PendingInvitations';
import { OnboardingWizard } from '../components/onboarding/OnboardingWizard';
import {
  useFamilies,
  useCreateFamily,
  useChildren,
  useCreateChild,
  useInvitations,
  useCreateInvitation,
  useResendInvitation,
  useOnboarding,
  useUpdateOnboarding,
  useMyInvitations,
} from '../hooks/api';
import { membershipOf, pickActiveFamily } from '../hooks/useMembership';

const OnboardingPage = () => {
  const navigate = useNavigate();
  const { data: families = [], isLoading: familiesLoading } = useFamilies();
  const [activeFamilyId, setActiveFamilyId] = useState<string | undefined>();
  const [ownFamily, setOwnFamily] = useState(false);
  // Someone with no family yet may have been invited and lost the link: offer that first.
  const { data: waiting = [], isLoading: waitingLoading } = useMyInvitations(
    !familiesLoading && families.length === 0,
  );

  const { data: children = [] } = useChildren(activeFamilyId);
  const { data: invitations = [] } = useInvitations(activeFamilyId);
  const { data: onboarding } = useOnboarding(activeFamilyId);

  const createFamily = useCreateFamily();
  const createChild = useCreateChild();
  const createInvitation = useCreateInvitation();
  const resendInvitation = useResendInvitation();
  const updateOnboarding = useUpdateOnboarding();

  useEffect(() => {
    // The caller's own family; a family they only view has no onboarding.
    const firstFamily = pickActiveFamily(families);
    if (!activeFamilyId && firstFamily && membershipOf(firstFamily).kind === 'parent') {
      setActiveFamilyId(firstFamily.id);
    }
  }, [activeFamilyId, families]);

  const onboardingStates = onboarding ? [onboarding] : [];

  const handleCreateFamily = async (name: string, timeZone: string, fullName: string) => {
    const family = await createFamily.mutateAsync({ name, timeZone, fullName });
    setActiveFamilyId(family.id);
    try {
      await updateOnboarding.mutateAsync({
        familyId: family.id,
        currentStep: 'child',
        completedSteps: ['family'],
      });
    } catch (error) {
      console.error('Failed to update onboarding after family creation:', error);
    }
  };

  const handleAddChild = async (child: {
    fullName: string;
    dateOfBirth: string;
    school?: string;
    medicalNotes?: string;
  }) => {
    if (!activeFamilyId) return;
    await createChild.mutateAsync({ familyId: activeFamilyId, ...child });
    if (!onboarding?.completedSteps?.includes('child')) {
      await updateOnboarding.mutateAsync({
        familyId: activeFamilyId,
        currentStep: 'invite',
        completedSteps: Array.from(new Set([...(onboarding?.completedSteps ?? []), 'child'])),
      });
    }
  };

  const handleInvite = async (
    familyId: string,
    email: string,
    role: 'primary' | 'co-parent',
    name?: string,
  ) => {
    await createInvitation.mutateAsync({ familyId, email, role, name });
    if (!onboarding?.completedSteps?.includes('invite')) {
      await updateOnboarding.mutateAsync({
        familyId,
        currentStep: 'review',
        completedSteps: Array.from(new Set([...(onboarding?.completedSteps ?? []), 'invite'])),
      });
    }
  };

  const handleResendInvite = async (invitationId: string) => {
    if (!activeFamilyId) return;
    await resendInvitation.mutateAsync({ id: invitationId, familyId: activeFamilyId });
  };

  const handleComplete = async (familyId: string) => {
    try {
      await updateOnboarding.mutateAsync({
        familyId,
        isComplete: true,
        currentStep: 'complete',
        completedSteps: Array.from(new Set([...(onboarding?.completedSteps ?? []), 'review'])),
      });
    } finally {
      // Navigate to dashboard after completing onboarding, even if the update fails.
      navigate('/dashboard', { replace: true });
    }
  };

  if (familiesLoading || (families.length === 0 && waitingLoading)) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50 dark:bg-slate-900">
        <p className="text-slate-500 dark:text-slate-400">Loading onboarding...</p>
      </div>
    );
  }

  if (families.length === 0 && waiting.length > 0 && !ownFamily) {
    return <PendingInvitations invitations={waiting} onSetUpOwnFamily={() => setOwnFamily(true)} />;
  }

  return (
    <OnboardingWizard
      families={families}
      children={children}
      invitations={invitations}
      onboardingStates={onboardingStates}
      activeFamilyId={activeFamilyId}
      onCreateFamily={handleCreateFamily}
      onAddChild={handleAddChild}
      onInviteCoParent={handleInvite}
      onResendInvite={handleResendInvite}
      onCompleteOnboarding={handleComplete}
    />
  );
};

export default OnboardingPage;
