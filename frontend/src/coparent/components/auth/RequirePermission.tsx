import { Navigate } from 'react-router-dom';

import type { FamilyPermission } from '../../lib/api/client';
import { useActiveFamily } from '../../hooks/useMembership';

interface RequirePermissionProps {
  permission: FamilyPermission;
  /** Also let in someone with no family at all (onboarding is where a first family is made). */
  allowWithoutFamily?: boolean;
  children: React.ReactNode;
}

/**
 * A page only for members holding `permission`. Anyone else who reaches its address (an old
 * link, a bookmark) lands on the dashboard rather than a page whose every request is refused.
 */
export function RequirePermission({ permission, allowWithoutFamily, children }: RequirePermissionProps) {
  const { family, isLoading, can } = useActiveFamily();
  if (isLoading) return null;
  if (!family && allowWithoutFamily) return <>{children}</>;
  if (!can(permission)) return <Navigate to="/dashboard" replace />;
  return <>{children}</>;
}
