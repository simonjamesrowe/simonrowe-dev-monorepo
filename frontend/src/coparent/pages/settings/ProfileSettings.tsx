import { ProfileCard } from '../../components/settings/ProfileCard';
import { useToast } from '../../components/ui/ToastProvider';
import { useCurrentParentId, useCurrentUser, useParents, useUpdateCurrentUser } from '../../hooks/api';
import { useActiveFamily } from '../../hooks/useMembership';

/**
 * Settings → Your profile. It edits the signed-in parent, never "the primary parent": PATCH /me
 * renames the caller, so showing somebody else's name here would rename you to them on Save.
 */
export function ProfileSettings() {
  const { familyId } = useActiveFamily();
  const currentParentId = useCurrentParentId(familyId);
  const { data: currentUser } = useCurrentUser();
  const { data: parents = [], isLoading } = useParents(familyId);
  const updateCurrentUser = useUpdateCurrentUser();
  const { showToast } = useToast();
  const me = parents.find((parent) => parent.id === currentParentId);

  return (
    <>
      <div className="cp-settings__pane-head">
        <div>
          <h2 className="cp-settings__title">Your profile</h2>
          <p className="cp-settings__intro">Your name is how CoParent shows you to everyone in the family.</p>
        </div>
      </div>
      {me ? (
        <ProfileCard
          // A fresh card after a save starts its field from what was saved.
          key={me.fullName}
          fullName={me.fullName}
          email={me.email ?? currentUser?.email ?? ''}
          onSaveName={async (fullName) => {
            await updateCurrentUser.mutateAsync({ fullName });
            showToast({ variant: 'success', title: 'Saved', description: 'Your name is updated.' });
          }}
        />
      ) : (
        <p className="cp-settings__muted">{isLoading ? 'Loading…' : 'Your profile could not be found.'}</p>
      )}
    </>
  );
}
