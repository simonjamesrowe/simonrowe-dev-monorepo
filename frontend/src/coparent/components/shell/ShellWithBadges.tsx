import { useDocuments, useExpenseSummary, useLearning, useSchoolOffers } from '../../hooks/api';
import { useActiveFamily } from '../../hooks/useMembership';

import { AppShell, type AppShellProps } from './AppShell';

/**
 * The shell, with counts of what is waiting on the signed-in parent beside the nav items, and
 * only the items the signed-in member may open. Rendered inside the protected route, so these
 * queries only run once someone is signed in, and each only for a member allowed to make it.
 */
export function ShellWithBadges(props: AppShellProps) {
  const { familyId, can, membership } = useActiveFamily();
  const { data: summary } = useExpenseSummary(can('EXPENSES') ? familyId : undefined);
  // Letters from school waiting to be kept or dismissed.
  const { data: offers } = useSchoolOffers(can('SCHOOL_OFFERS') ? familyId : undefined);
  // Someone who sees only shared documents gets Documents once something is shared with them.
  const sharedOnly = can('DOCUMENTS_READ_SHARED') && !can('DOCUMENTS_READ_ALL');
  const shared = useDocuments(sharedOnly ? familyId : undefined);
  const nothingShared = sharedOnly && (shared.data?.length ?? 0) === 0;
  // Most families have no child in the learning game, so Learning waits until one is linked.
  const learning = useLearning(can('LEARNING') ? familyId : undefined);
  const nobodyLinked = (learning.data?.children.length ?? 0) === 0;

  const navigationItems = props.navigationItems
    .filter((item) => !item.permission || can(item.permission))
    .filter((item) => !(item.href === '/documents' && nothingShared))
    .filter((item) => !(item.href === '/learning' && nobodyLinked))
    .map((item) => {
      if (item.href === '/expenses') return { ...item, badge: summary?.needsYourAction || undefined };
      if (item.href === '/documents') return { ...item, badge: offers?.length || undefined };
      return item;
    });
  return (
    <AppShell
      {...props}
      navigationItems={navigationItems}
      user={props.user && {
        ...props.user,
        roleLabel: membership?.kind === 'viewer' ? 'Family viewer' : 'Parent',
      }}
      assistantEnabled={Boolean(props.assistantEnabled) && can('ASSISTANT')}
    />
  );
}
