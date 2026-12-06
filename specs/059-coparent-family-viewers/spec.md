# CoParent family viewers: spec (2026-12-06)

A parent can invite someone outside the couple, such as a grandparent, an aunt or a regular
babysitter, to **view** the family: who has the children, what is coming up, who to call. A
viewer never writes anything and never sees money, messages or the parents' negotiations.

## 1. What a viewer sees

| Area | Viewer | Notes |
|---|---|---|
| Family name, time zone | Read | |
| Parents | Names, colours, avatars | **No email addresses.** Invited co-parents too, because the calendar names them. |
| Children | Name, date of birth, school, class | **Medical notes only with the "medical notes" grant** (§3). |
| Calendar events | Read | Except events marked **Parents only** (§4.1). |
| Custody / rota | Read | Who has the children each day. The rota's setup is visible in the event, as it is to parents. |
| Event categories | Read | Needed to render the calendar. |
| Contacts | Read | Not archived ones, and no edit history. |
| Documents | **Only documents marked "Share with family viewers"**, and only with the "shared documents" grant | No edit history, no school offers. |
| Dashboard | Cut-down | Today's custody, next handover, upcoming events, birthdays. Built from the reads above; no new endpoint. |
| Schedule change requests | No | Negotiations between the parents. |
| School event suggestions | No | Waiting for a parent to approve. Accepted ones are on the calendar. |
| Expenses, receipts, settlements, statements | No | |
| Messages and permission requests | No | |
| Quick add / assistant | No | It writes, and each use costs a model call. |
| Invitations, other viewers | No | |
| Edit history of anything | No | It shows who changed what, and disputes. |
| Onboarding, family setup, settings beyond their own profile | No | |

A viewer sees **all the children** in the family (decided 2026-12-06). Limiting a viewer to some
children is not built.

## 2. Who manages viewers

- **Either active parent** can invite a viewer, change their grants, or remove them. This is
  deliberately looser than inviting a co-parent, which stays primary-only.
- When a viewer is invited, **the other active parent is emailed** (who was invited, by whom,
  which grants) with a link to remove them. Before the co-parent has joined, nobody is emailed:
  the same rule `ExpenseMailer` follows, because the parent here decides alone until then.
- A viewer can **leave** a family themselves.
- Removing a viewer takes effect on their next request. Nothing is deleted: the row is marked
  `removed` and reused if the same email is invited again, with fresh grants.
- A person cannot be a parent and a viewer of the same family. Accepting a viewer invitation as
  an active parent of that family is refused, and so is inviting a parent's email as a viewer.

## 3. Grants

One fixed role with two switches, set at invite time and editable later by either parent. Both
default **off**.

- **Medical notes**: shows each child's `medicalNotes` (allergies, conditions). Someone looking
  after the children may need it.
- **Shared documents**: shows documents a parent has marked "Share with family viewers", for
  example a passport and a consent letter for a holiday with the grandparents.

Anything finer is configuration nobody maintains.

## 4. New per-item settings

### 4.1 Calendar: Parents only
- A new `parentsOnly` flag on an event (null means false). The event form gets "Only parents can
  see this". For things like mediation, a solicitor or a parent's own plans.
- **Custody events cannot be parents-only** (400). A hidden custody block would give a viewer the
  wrong answer to "who has them that day".
- Existing events stay visible to viewers. Being visible is the point of inviting one; a parent
  marks what should not be.

### 4.2 Documents: Share with family viewers
- A new `sharedWithViewers` flag on a document (null means false), a switch on the edit form.
- Off by default and for every existing document. The library holds passports and NHS letters.
- The rule applies to the file download as well as the listing: a viewer who guesses a file URL
  gets the same answer as for a document that does not exist.

## 5. The viewer's experience

- They accept the invitation through the existing accept page, signed in with the invited email.
- The nav shows only what they can see: Dashboard, Calendar, Contacts, and Documents when they
  hold the grant and something is shared. Edit controls are not rendered.
- A viewer with no family of their own is **not sent to onboarding**.
- If someone is a parent in their own family and a viewer in another, the app opens **their own
  family**. There is no family switcher in v1 (decided 2026-12-06); the viewed family is reachable
  only by people who have no family of their own. Revisit when someone needs both.
- Viewers receive **no email** in v1 (no reminders, no expense or document notices). A weekly
  "what's on" email is a likely v2.

## 6. Security model (the part this feature exists to fix)

Today every check is `requireMember(familyId)` (77 call sites) or `requirePrimary`, which only
asks "is there an active row in `parents` for this family". Membership is all-or-nothing, so any
new kind of member would get everything, including expenses and messages.

This feature replaces that with **explicit permissions, denied by default**:

- Every endpoint declares the permission it needs, and every service asks for a permission, not
  for membership. There are no viewer-specific endpoints: a viewer calls the same APIs as a
  parent, and gets less back.
- A viewer is **not** a row in `parents`. Viewers live in their own collection, so every existing
  query over `parents` (custody parents, expense couples, message recipients, reminder and notice
  recipients, Quick add's parent lists) stays correct by construction, with nothing to audit.
- Non-members still get **404** (no hint that the family exists). A member without the permission
  gets **403**.
- A **sweep test** calls every CoParent endpoint as a viewer and fails unless it is refused or on
  the viewer allowlist, so a new endpoint is refused to viewers until someone decides otherwise.

**Behaviour for parents does not change.** In particular, either parent can still rename and
soft-delete the family (decided 2026-12-06: keep as today and raise it separately). The refactor
maps each existing check to the permission that reproduces it exactly.

## 7. Not in v1

- Limiting a viewer to some children.
- A family switcher for people who are a parent in one family and a viewer in another.
- Any email to viewers.
- Viewer write access of any kind (adding an event, ticking off a pickup).
- Tightening who can rename or delete a family. Raised separately (§6).
