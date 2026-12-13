import { CoParentInvitations } from '../../components/settings/CoParentInvitations';
import { FamilyViewers } from '../../components/family/FamilyViewers';
import { InvitationHistory } from '../../components/settings/InvitationHistory';
import { ParentsCard } from '../../components/settings/ParentsCard';
import { useToast } from '../../components/ui/ToastProvider';
import {
  fetchInvitationLink,
  useCancelInvitation,
  useChangeInvitationEmail,
  useCreateInvitation,
  useCurrentParentId,
  useInvitations,
  useParents,
  useRefreshInvitationHistory,
  useResendInvitation,
  useUpdateParentRole,
} from '../../hooks/api';
import { useActiveFamily } from '../../hooks/useMembership';
import { apiErrorMessage } from '../../lib/api/errorMessage';

/** Settings → People: parents and roles, co-parent invitations, and family viewers. */
export function PeopleSettings() {
  const { family, can } = useActiveFamily();
  const familyId = family?.id;
  const currentParentId = useCurrentParentId(familyId);
  const canReadInvitations = can('INVITATIONS_READ');
  // Inviting a co-parent, and resending, copying, redirecting or cancelling that invitation, is
  // the primary parent's alone; without the permission none of it is offered.
  const canInviteCoParent = can('COPARENT_INVITE');
  const { data: parents = [] } = useParents(familyId);
  const { data: invitations = [] } = useInvitations(canReadInvitations ? familyId : undefined);
  const createInvitation = useCreateInvitation();
  const resendInvitation = useResendInvitation();
  const cancelInvitation = useCancelInvitation();
  const changeInvitationEmail = useChangeInvitationEmail();
  const updateParentRole = useUpdateParentRole();
  const { showToast } = useToast();
  const refreshInvitationHistory = useRefreshInvitationHistory();

  if (!familyId) return null;

  const run = (action: Promise<unknown>, success: string) =>
    action
      .then(() => showToast({ variant: 'success', title: success }))
      .catch((error: unknown) =>
        showToast({ variant: 'error', title: 'That did not work', description: apiErrorMessage(error, 'Try again.') }),
      );

  return (
    <>
      <div className="cp-settings__pane-head">
        <div>
          <h2 className="cp-settings__title">People</h2>
          <p className="cp-settings__intro">Everyone in {family.name}, and everyone invited to join.</p>
        </div>
      </div>
      <ParentsCard
        parents={parents}
        currentParentId={currentParentId}
        onAssignRole={(id, role) => void run(updateParentRole.mutateAsync({ id, familyId, role }), 'Role changed')}
      />
      {canReadInvitations && (
        <CoParentInvitations
          familyId={familyId}
          // Family viewers' invitations sit on the invited viewer's own row, below.
          invitations={invitations.filter((invitation) => invitation.role !== 'viewer')}
          onInvite={
            canInviteCoParent
              ? async (id, email, role, name) => {
                  await createInvitation.mutateAsync({ familyId: id, email, role, name });
                  showToast({ variant: 'success', title: 'Invitation sent', description: `It is on its way to ${email}.` });
                }
              : undefined
          }
          onResend={
            canInviteCoParent
              ? (id) => void run(resendInvitation.mutateAsync({ id, familyId }), 'Invitation resent')
              : undefined
          }
          onCancel={
            canInviteCoParent
              ? (id) => void run(cancelInvitation.mutateAsync({ id, familyId }), 'Invitation cancelled')
              : undefined
          }
          // Only the primary parent may read a link; a co-parent would just be refused.
          onGetLink={
            canInviteCoParent
              ? async (id) => {
                  const link = await fetchInvitationLink(id);
                  void refreshInvitationHistory(id);
                  return link;
                }
              : undefined
          }
          onChangeEmail={
            canInviteCoParent ? (id, email) => changeInvitationEmail.mutateAsync({ id, familyId, email }) : undefined
          }
          historyFor={canInviteCoParent ? (id) => <InvitationHistory invitationId={id} /> : undefined}
        />
      )}
      {can('VIEWERS_MANAGE') && <FamilyViewers familyId={familyId} canReadInvitations={canReadInvitations} />}
    </>
  );
}
