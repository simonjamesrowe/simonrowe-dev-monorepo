import { useSearchParams } from 'react-router-dom';

import { ChildrenSection } from '../../components/settings/ChildrenSection';
import { useChildren, useCreateChild, useSaveSchoolCalendar, useUpdateChild } from '../../hooks/api';
import { useActiveFamily } from '../../hooks/useMembership';

/** Settings → Children. `?childId=` opens that child's editor, as links from elsewhere expect. */
export function ChildrenSettings() {
  const { familyId } = useActiveFamily();
  const [searchParams, setSearchParams] = useSearchParams();
  const { data: children = [] } = useChildren(familyId);
  const createChild = useCreateChild();
  const updateChild = useUpdateChild();
  const saveSchoolCalendar = useSaveSchoolCalendar();
  const childIdToEdit = searchParams.get('childId')?.trim() || undefined;

  if (!familyId) return null;

  return (
    <ChildrenSection
      children={children}
      childIdToEdit={childIdToEdit}
      onCloseChildEditor={() => {
        if (searchParams.has('childId')) setSearchParams({}, { replace: true });
      }}
      onAddChild={(child) => createChild.mutateAsync({ familyId, ...child })}
      onUpdateChild={(id, updates) => updateChild.mutateAsync({ id, ...updates })}
      onSaveSchoolCalendar={(id, link) => saveSchoolCalendar.mutateAsync({ id, link })}
    />
  );
}
