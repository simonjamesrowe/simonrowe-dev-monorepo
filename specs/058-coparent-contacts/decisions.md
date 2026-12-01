# CoParent contacts: decisions (2026-12-01)

The children's address book: the school office and class teacher, a tutor, the football club,
the childminder, the GP and dentist, grandparents.

## Where and who
- **Its own Contacts page** in the main nav, after Documents (`/contacts`). A searchable list
  grouped by kind, filterable by child. Not a section of each child's profile: a childminder or
  school office shared by both children would be entered, or shown, twice.
- A contact is for **one or more children, or the whole family** (no children ticked). Documents
  allow one child or the whole family; a contact needs more, because one childminder or tutor
  often serves two named children of three.
- Seven fixed kinds, in this order: School, Health, Clubs and activities, Childcare, Tutoring,
  Family and friends, Other (`ContactKind`). The page groups by them.

## Sharing and lifecycle (same as Documents)
- **Both parents see every contact**; either can add or edit. Nothing private.
- **Archive, never delete**; either parent can restore. Archived contacts are listed under
  "Archived".
- Works before the co-parent joins; they see everything on joining.
- **No emails** about contact changes. A new phone number is not news.
- Every write is guarded on the contact's `version` (409 when stale), and the audit records name
  the acting parent and the kind only, never the contact's name, numbers or address.

## What a contact holds
- Name (the person, or the place), organisation, role, up to five phone numbers and five email
  addresses each with an optional label, a postal address, a website and a note.
- At least one way to reach them: a phone, email, address or website.
- Phones: digits, spaces and `+ ( ) - .`, at least three digits. Emails: loose shape check.
  Websites: http or https with a host, decided by parsing; a bare `club.example` is stored as
  `https://club.example`. Every check walks characters, so input length cannot make it expensive.

## Quick add
- CoParent has no question-answering assistant (Quick add is its only model surface, as spec 057
  §2.4 records), so "the assistant can answer from contacts" is delivered as a read-only
  `find_contacts` lookup the model calls before proposing, plus the page's search box for
  "what's the coach's number?".
- `find_contacts` returns who, never how: id, kind, name, organisation, role and children. No
  number, email, address, website or note, because matching a person needs none of them.
- `CREATE_CONTACT` (a message, signature, flyer or business card that gives a way to reach
  someone) and `UPDATE_CONTACT` (a known contact's new details). On an update a blank field keeps
  what is there; a phone or email replaces the first one, keeping its label, or is added when
  there is none; children are replaced only when the card names some, so an update cannot turn
  a child's contact into a whole-family one.
- A contact card is approved with JSON, like every non-document card. Its id is the action's
  operation id, so a retried approval never adds a second contact, and an update whose values are
  already in place writes nothing.

## Not in v1
- Saving a contact to the phone (vCard), and contacts offered from school mail (Term Time).
