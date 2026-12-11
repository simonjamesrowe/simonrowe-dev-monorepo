import { FamilyDetailsCard, type FamilyDetailsUpdate } from '../../components/settings/FamilyDetailsCard';
import { useToast } from '../../components/ui/ToastProvider';
import { useUpdateFamily } from '../../hooks/api';
import { useActiveFamily } from '../../hooks/useMembership';

/** Settings → Family: the family's name and time zone. */
export function FamilySettings() {
  const { family, can } = useActiveFamily();
  const updateFamily = useUpdateFamily();
  const { showToast } = useToast();
  if (!family) return null;

  const save = async (updates: FamilyDetailsUpdate) => {
    await updateFamily.mutateAsync({ id: family.id, ...updates });
    showToast({ variant: 'success', title: 'Saved', description: 'The family details are updated.' });
  };

  return (
    <>
      <div className="cp-settings__pane-head">
        <div>
          <h2 className="cp-settings__title">Family</h2>
          <p className="cp-settings__intro">What the family is called, and the time zone it runs on.</p>
        </div>
      </div>
      <FamilyDetailsCard family={family} onSave={can('FAMILY_EDIT') ? save : undefined} />
    </>
  );
}
