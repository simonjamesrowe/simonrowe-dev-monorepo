import { membershipOf } from '../../hooks/useMembership';
import type { Family } from '../../lib/api/client';

/** What a viewer can see, in words, from their own permissions. */
export function viewerAccessSummary(family: Family): string {
  const { permissions } = membershipOf(family);
  const parts = ["this family's calendar", 'contacts'];
  if (permissions.includes('CHILD_MEDICAL_READ')) parts.push("the children's medical notes");
  if (permissions.includes('DOCUMENTS_READ_SHARED')) parts.push('documents the parents share with you');
  const last = parts.pop();
  return `You can view ${parts.join(', ')} and ${last}.`;
}
