package com.simonrowe.coparent.shared;

/**
 * Everything a family member can be allowed to do, one constant per decision. Endpoints and
 * services ask for one of these, never for "membership", so a new kind of member gets nothing
 * until a permission is granted to it on purpose.
 *
 * <p>Field and row visibility are permissions too ({@link #CHILD_MEDICAL_READ},
 * {@link #MEMBER_EMAILS_READ}, {@link #HISTORY_READ}, {@link #ARCHIVE_READ},
 * {@link #CALENDAR_PARENTS_ONLY_READ}, {@link #DOCUMENTS_READ_ALL}), so what a member sees is
 * decided by the same table as what they may call. {@link FamilyGrants} holds that table.
 */
public enum FamilyPermission {
  /** The family's name and time zone. */
  FAMILY_READ,
  /** Rename or soft-delete the family. Both parents, as before viewers existed. */
  FAMILY_EDIT,
  /** The family's parents: names, colours and avatars. */
  MEMBERS_READ,
  /** The parents' email addresses. */
  MEMBER_EMAILS_READ,
  /** Change a parent's role, or rename a co-parent who has not joined yet. Primary only. */
  PARENTS_MANAGE,
  /** List the family's invitations. */
  INVITATIONS_READ,
  /** Send, resend, share or cancel an invitation; which kind is decided by the two below. */
  INVITE,
  /** Invite a parent (primary or co-parent). Primary only. */
  COPARENT_INVITE,
  /** Invite, change or remove a family viewer. Both parents. */
  VIEWERS_MANAGE,
  /** Leave a family you only view. Viewers only. */
  FAMILY_LEAVE,
  /** Family setup progress. */
  ONBOARDING,
  /** The children's profiles, without medical notes. */
  CHILDREN_READ,
  /** Add, edit or remove a child, or link their school class. */
  CHILDREN_EDIT,
  /**
   * How a child is getting on in the learning game, once its owner has linked them, and telling
   * them well done. Everyone who can see the children holds it: nothing in the family changes.
   */
  LEARNING,
  /** A child's medical notes. */
  CHILD_MEDICAL_READ,
  /** Calendar events, custody and event categories. */
  CALENDAR_READ,
  /** Events a parent marked "Only parents can see this". */
  CALENDAR_PARENTS_ONLY_READ,
  /** Add, change or delete events and categories. */
  CALENDAR_EDIT,
  /** Ask for, answer or withdraw a schedule change. */
  SCHEDULE_CHANGES,
  /** School events offered for the calendar. */
  SCHOOL_SUGGESTIONS,
  /** The shared address book. */
  CONTACTS_READ,
  /** Add, edit, archive or restore a contact. */
  CONTACTS_EDIT,
  /** Archived contacts and documents. */
  ARCHIVE_READ,
  /** Documents marked "Share with family viewers". Parents hold it too. */
  DOCUMENTS_READ_SHARED,
  /** Every document, shared or not. */
  DOCUMENTS_READ_ALL,
  /** Add, edit, version, archive or restore a document, or have one read by the model. */
  DOCUMENTS_EDIT,
  /** Letters and reports offered from school mail. */
  SCHOOL_OFFERS,
  /** Expenses, receipts and settlements. */
  EXPENSES,
  /** Bank statement import. */
  STATEMENTS,
  /** Messages and permission requests. */
  MESSAGES,
  /** Quick add. */
  ASSISTANT,
  /** Who changed what: the edit history on contacts, documents and the like. */
  HISTORY_READ,
  /**
   * The caller's own private concerns log. Parents only, and even then a parent reaches only
   * the entries they wrote: the service filters every read on the author.
   */
  CONCERNS
}
