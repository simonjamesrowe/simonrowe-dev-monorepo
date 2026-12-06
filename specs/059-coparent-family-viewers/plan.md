# CoParent family viewers: plan

Spec: `spec.md`. Planned as three pull requests; shipped as one on request (2026-12-06),
built in this order:

1. **Permissions** (backend only, no behaviour change). Replace membership checks with explicit
   permissions and add the deny-by-default guard.
2. **Viewers** (backend). The viewer collection, invitations, grants, visibility rules, emails,
   backup.
3. **Viewer UI** (frontend). Nav, dashboard, settings, the two new switches.

PR 1 is useful even if the feature stalls: it makes every endpoint's access rule visible and
tested.

## PR 1: explicit permissions

### 1.1 The model

```java
public enum FamilyPermission {
  FAMILY_READ, FAMILY_EDIT,              // rename, soft-delete (both parents today; §6 of spec)
  MEMBERS_READ, MEMBER_EMAILS_READ,
  PARENT_ROLES_MANAGE, COPARENT_INVITE,  // primary only, as today
  INVITATIONS_READ,
  CHILDREN_READ, CHILDREN_EDIT, CHILD_MEDICAL_READ,
  CALENDAR_READ, CALENDAR_PARENTS_ONLY_READ, CALENDAR_EDIT,
  SCHEDULE_CHANGES, SCHOOL_SUGGESTIONS,
  CONTACTS_READ, CONTACTS_EDIT,
  DOCUMENTS_READ_SHARED, DOCUMENTS_READ_ALL, DOCUMENTS_EDIT, SCHOOL_OFFERS,
  EXPENSES, STATEMENTS, MESSAGES, ASSISTANT, ONBOARDING,
  HISTORY_READ
}
```

- `FamilyRole` (`PRIMARY`, `CO_PARENT`, later `VIEWER`) maps each role to its permission set, in
  one place (`FamilyGrants`). Field and row visibility are permissions too
  (`CHILD_MEDICAL_READ`, `MEMBER_EMAILS_READ`, `HISTORY_READ`, `CALENDAR_PARENTS_ONLY_READ`,
  `DOCUMENTS_READ_ALL`), so there is one mechanism, not a permission system plus a set of
  `isViewer` checks.
- `FamilyMember` is a sealed interface: `ParentMember(Parent)` now, `ViewerMember(FamilyViewer)` in
  PR 2. It exposes `id()`, `familyId()`, `displayName()`, `can(FamilyPermission)`.

### 1.2 The policy

`CoparentAccessPolicy` loses `requireMember` and `requirePrimary` (deleted, so nothing can call
them) and gains:

- `FamilyMember require(ObjectId familyId, FamilyPermission permission)`: 404 when the caller is
  not a member, 403 when the member lacks the permission.
- `Parent requireParent(ObjectId familyId, FamilyPermission permission)`: the same, and refuses
  any non-parent with 403 even if a future grant were added. Every write uses this, because
  writes record a parent as the actor.

Each of the 77 call sites is mapped to the permission that reproduces today's rule. Today
`requirePrimary` guards invitation create/resend/link/cancel and role changes, so those map to
`COPARENT_INVITE` and `PARENT_ROLES_MANAGE`; everything else maps to a permission both parent
roles hold. A table of the mapping goes in the PR description for review.

### 1.3 The guard at the HTTP boundary

Service checks stay authoritative (they are also reached from Quick add's action executor, and
they do the row and field filtering), but on their own a missing check is silent. So:

- **`@RequiresFamilyPermission(X)` on every CoParent handler**, or `@NoFamilyScope` on the few
  that are not about one family (`/me`, `GET`/`POST /families`, `/invitations/accept`).
- **`FamilyPermissionInterceptor`** runs in `preHandle`, before body binding and `@Valid`, so a
  refused caller gets 403 rather than a validation 400 that hides whether the check exists. It
  finds the target family from the `{familyId}` path variable, or for the five resource-shaped
  routes from a resolver keyed on the variable name: `childId`, `parentId`, `invitationId`,
  `conversationId`, `permissionId`.
- **Startup fails** if a `/api/coparent/**` handler has neither annotation, or a family-scoped
  handler has no variable the interceptor can resolve. A forgotten annotation cannot ship.

### 1.4 Tests

- `FamilyGrantsTest`: the role-to-permission table, including that `CO_PARENT` holds
  `FAMILY_EDIT` (pins "keep as today").
- `CoparentEndpointAnnotationTest`: every handler from `RequestMappingHandlerMapping` under
  `/api/coparent` carries exactly one of the two annotations (the same check as startup, but with
  a readable failure).
- Existing CoParent integration tests stay green unchanged. That is the "no behaviour change"
  proof.
- A co-parent calling a primary-only endpoint still gets 403 (already covered; checked).

## PR 2: viewers

### 2.1 Data

- **`family_viewers`** (`FamilyViewer` record, coparent database): `id`, `familyId`, `auth0Id`
  (null until accepted), `email`, `fullName`, `relationship` (optional, at most 40 characters,
  "Grandma"), `status` (`invited` / `active` / `removed`), `grants` (`medicalNotes`,
  `sharedDocuments`), `invitedBy`, `acceptedAt`, `removedAt`, `removedBy`, `createdAt`,
  `updatedAt`.
- One row per family and email, ever: unique index `(familyId, email)`. Re-inviting a removed
  viewer reuses the row with fresh grants, the same pattern as `InvitedParents` and `uninvited`.
  Unique partial index `(familyId, auth0Id)` where `auth0Id` is a string.
- `CalendarEvent.parentsOnly` and `FamilyDocument.sharedWithViewers`, both nullable `Boolean`.
- `V073CreateCoparentViewers` creates the indexes. `family_viewers` joins
  `COPARENT_BACKUP_COLLECTIONS` and `COPARENT_IMPORT_ORDER`, and `ensureCoparentIndexes()` calls
  `V073.createIndexes`. `CoparentBackupCoverageTest` pins all three.

### 2.2 Membership

- `CoparentAccessPolicy.require` looks in `parents` first, then in `family_viewers` for an
  `active` row. `ViewerMember.can` = the `VIEWER` role set plus `CHILD_MEDICAL_READ` and
  `DOCUMENTS_READ_SHARED` when the grants say so.
- `VIEWER` holds: `FAMILY_READ`, `MEMBERS_READ`, `CHILDREN_READ`, `CALENDAR_READ`,
  `CONTACTS_READ`, `FAMILY_LEAVE`. Nothing else.
- New permissions: `VIEWERS_MANAGE` (both parent roles) and `FAMILY_LEAVE` (viewers only).
- `GET /families` and `/me` include families the caller views, each with its membership
  (`kind`, `role`, `permissions`). `currentUser().needsOnboarding` is false when the caller has
  an active viewer membership.

### 2.3 Invitations

The existing invitation endpoints and accept flow, not new ones:
- `role` accepts `viewer`, with optional top-level `relationship` and `grants`. Inviting a viewer
  needs `VIEWERS_MANAGE`; inviting a parent still needs `COPARENT_INVITE`. Resend, link and cancel
  check the permission for the invitation's role.
- Creating a viewer invitation reserves the `family_viewers` row (`invited`). It never touches
  `InvitedParents`, so no `parents` row is reserved for a viewer.
- Refused: a viewer invite to an email that is an active or invited parent of the family; a
  parent invite to an active viewer's email (remove them first).
- `accept` for a viewer invitation adopts the reserved row (`auth0Id`, `active`, name from the
  caller's profile). Refused when the caller is an active parent of that family.
- `ViewerMailer` emails the other active parent on invite (§2 of spec), best-effort and behind
  `coparent.email-enabled`, like the other mailers.

### 2.4 Managing viewers

- `GET /families/{familyId}/viewers` (`VIEWERS_MANAGE`): invited and active viewers.
- `PATCH /families/{familyId}/viewers/{viewerId}` (`VIEWERS_MANAGE`): relationship, grants.
- `POST /families/{familyId}/viewers/{viewerId}/remove` (`VIEWERS_MANAGE`), and
  `POST /families/{familyId}/viewers/leave` (`FAMILY_LEAVE`, a permission only viewers hold).
  Audited without the viewer's email.

### 2.5 Visibility, applied in the query, not after it

- **Calendar**: list and detail add `parentsOnly != true` to the Mongo criteria when the member
  lacks `CALENDAR_PARENTS_ONLY_READ`. Custody events refuse `parentsOnly: true`.
- **Documents**: the lookup used by listing, detail and file download adds
  `sharedWithViewers: true` and `archivedAt: null` when the member lacks `DOCUMENTS_READ_ALL`, so
  the file route cannot bypass it. A viewer without the shared-documents grant gets 403 from
  `DOCUMENTS_READ_SHARED`.
- **Children**: `medicalNotes` is null without `CHILD_MEDICAL_READ`.
- **Parents**: `email` is null without `MEMBER_EMAILS_READ`.
- **Contacts**: archived contacts are excluded and history is empty without `HISTORY_READ`.
- **History** anywhere a detail response carries it: empty without `HISTORY_READ`.

### 2.6 Tests

- **`CoparentViewerEndpointSweepTest`**, the mechanical guard. Seeds a family with one of every
  resource and an active viewer holding **both** grants (the most a viewer can have). Enumerates
  every handler under `/api/coparent`, fills path variables from a fixture map (an unknown
  variable name fails the test, naming it), sends an empty body, and asserts **403** for every
  endpoint not on the `VIEWER_ALLOWED` list and **2xx** for every one on it. A new endpoint is
  therefore refused to viewers, and tested as such, without anyone remembering to.
- A second pass as a caller who is a parent of family B and a viewer of family A, against family
  A, so the service checks (not just the interceptor) are exercised for a member of another family.
- Visibility: a parents-only event, an unshared document and its file URL, medical notes, parent
  emails and contact history are each absent for a viewer and present for a parent. Each check
  mutation-tested (remove the filter, the test fails).
- Grants in asymmetric combinations: medical on and documents off, and the reverse.
- Removal: a removed viewer's next request is 404; re-inviting reuses the row with fresh grants.
- Invitation edges: parent email as viewer, viewer email as parent, accept as an existing parent.
- Every existing query over `parents` is untouched, so custody, expenses, messages and reminders
  cannot pick up a viewer. One test asserts it directly: a family with an active viewer gets no
  viewer in the custody parent list, the expense couple, message recipients or reminder recipients.

## PR 3: viewer UI

- A `useMembership(familyId)` hook over the membership from `/families`; components ask
  `can('CALENDAR_EDIT')`, never "is viewer".
- `OnboardingGuard`: skip onboarding when the caller's only membership is a viewer one. Pick the
  caller's own (parent) family first, otherwise the viewed one.
- Nav and routes: hide what the membership cannot read, and send direct visits to a hidden route
  to the dashboard. Edit buttons, Quick add and the "From school" drawer are not rendered without
  the permission.
- Dashboard: a viewer variant (today's custody, next handover, upcoming events, birthdays). It
  does not call the expense, approval or message APIs at all.
- Settings: a "Family viewers" section for parents (invite with relationship and the two grants,
  list, edit grants, remove), and "Leave this family" for a viewer.
- Event form: "Only parents can see this" (hidden for custody). Document form: "Share with family
  viewers".
- Tests that render these pages mock the membership hook in both shapes.
- `CLAUDE.md` Recent Changes entry and `docs/runbooks/` note once PR 2 lands.

## Open items to settle during implementation

- The exact permission for each of the 77 call sites: proposed in PR 1's description and
  reviewed there.
