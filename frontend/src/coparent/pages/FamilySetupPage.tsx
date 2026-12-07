import { useMemo } from 'react';
import { useSearchParams } from 'react-router-dom';

import { FamilySetupHub } from '../components/family/FamilySetupHub';
import {
  useParents,
  useChildren,
  useInvitations,
  useCreateChild,
  useUpdateChild,
  useUpdateFamily,
  useCreateInvitation,
  useResendInvitation,
  useCancelInvitation,
  useChangeInvitationEmail,
  fetchInvitationLink,
  useUpdateParentRole,
  useCurrentParentId,
  useSaveSchoolCalendar,
} from '../hooks/api';
import { useActiveFamily } from '../hooks/useMembership';

const FamilySetupPage = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const { families, familyId: activeFamilyId, isLoading: familiesLoading, can } = useActiveFamily();
  // Inviting a co-parent, and resending, copying or cancelling that invitation, is the primary
  // parent's alone; without the permission none of it is offered.
  const canInviteCoParent = can('COPARENT_INVITE');
  const currentParentId = useCurrentParentId(activeFamilyId);

  const { data: parents = [] } = useParents(activeFamilyId);
  const { data: children = [] } = useChildren(activeFamilyId);
  const { data: invitations = [] } = useInvitations(can('INVITATIONS_READ') ? activeFamilyId : undefined);

  const createChild = useCreateChild();
  const updateChild = useUpdateChild();
  const updateFamily = useUpdateFamily();
  const createInvitation = useCreateInvitation();
  const resendInvitation = useResendInvitation();
  const cancelInvitation = useCancelInvitation();
  const changeInvitationEmail = useChangeInvitationEmail();
  const updateParentRole = useUpdateParentRole();
  const saveSchoolCalendar = useSaveSchoolCalendar();

  const childIdToEdit = useMemo(() => {
    const raw = searchParams.get('childId');
    return raw && raw.trim().length > 0 ? raw : undefined;
  }, [searchParams]);

  const handleAddChild = async (child: {
    fullName: string;
    dateOfBirth: string;
    school?: string;
    medicalNotes?: string;
  }) => {
    if (!activeFamilyId) return;
    await createChild.mutateAsync({ familyId: activeFamilyId, ...child });
  };

  const handleUpdateChild = async (
    childId: string,
    updates: Partial<{
      fullName: string;
      dateOfBirth: string;
      school?: string;
      medicalNotes?: string;
    }>,
  ) => {
    if (!updates || Object.keys(updates).length === 0) return;
    await updateChild.mutateAsync({ id: childId, ...updates });
    if (searchParams.get('childId') === childId) {
      setSearchParams({}, { replace: true });
    }
  };

  const handleUpdateFamily = async (
    id: string,
    updates: Partial<{ name: string; timeZone: string }>,
  ) => {
    if (!updates || Object.keys(updates).length === 0) return;
    await updateFamily.mutateAsync({ id, ...updates });
  };

  const handleInvite = async (
    familyId: string,
    email: string,
    role: 'primary' | 'co-parent',
    name?: string,
  ) => {
    await createInvitation.mutateAsync({ familyId, email, role, name });
  };

  const handleResend = async (invitationId: string) => {
    if (!activeFamilyId) return;
    await resendInvitation.mutateAsync({ id: invitationId, familyId: activeFamilyId });
  };

  const handleCancel = async (invitationId: string) => {
    if (!activeFamilyId) return;
    await cancelInvitation.mutateAsync({ id: invitationId, familyId: activeFamilyId });
  };

  const handleChangeInviteEmail = async (invitationId: string, email: string) => {
    if (!activeFamilyId) return;
    await changeInvitationEmail.mutateAsync({ id: invitationId, familyId: activeFamilyId, email });
  };

  const handleAssignRole = async (parentId: string, role: 'primary' | 'co-parent') => {
    if (!activeFamilyId) return;
    await updateParentRole.mutateAsync({ id: parentId, familyId: activeFamilyId, role });
  };

  if (familiesLoading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50 dark:bg-slate-900">
        <p className="text-slate-500 dark:text-slate-400">Loading family setup...</p>
      </div>
    );
  }

  return (
    <FamilySetupHub
      families={families}
      parents={parents}
      children={children}
      invitations={invitations}
      activeFamilyId={activeFamilyId}
      currentParentId={currentParentId}
      childIdToEdit={childIdToEdit}
      onCloseChildEditor={() => setSearchParams({}, { replace: true })}
      onUpdateFamily={handleUpdateFamily}
      onAddChild={handleAddChild}
      onUpdateChild={handleUpdateChild}
      onSaveSchoolCalendar={(id, link) => saveSchoolCalendar.mutate({ id, link })}
      onInviteCoParent={canInviteCoParent ? handleInvite : undefined}
      onResendInvite={canInviteCoParent ? handleResend : undefined}
      onCancelInvite={canInviteCoParent ? handleCancel : undefined}
      // Only the primary parent may read a link; a co-parent would just be refused.
      onGetInviteLink={canInviteCoParent ? fetchInvitationLink : undefined}
      onChangeInviteEmail={canInviteCoParent ? handleChangeInviteEmail : undefined}
      onAssignRole={handleAssignRole}
    />
  );
};

export default FamilySetupPage;
