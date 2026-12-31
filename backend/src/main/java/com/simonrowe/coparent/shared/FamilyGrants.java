package com.simonrowe.coparent.shared;

import static com.simonrowe.coparent.shared.FamilyPermission.CALENDAR_READ;
import static com.simonrowe.coparent.shared.FamilyPermission.CHILDREN_READ;
import static com.simonrowe.coparent.shared.FamilyPermission.CHILD_MEDICAL_READ;
import static com.simonrowe.coparent.shared.FamilyPermission.CONTACTS_READ;
import static com.simonrowe.coparent.shared.FamilyPermission.COPARENT_INVITE;
import static com.simonrowe.coparent.shared.FamilyPermission.DOCUMENTS_READ_SHARED;
import static com.simonrowe.coparent.shared.FamilyPermission.FAMILY_LEAVE;
import static com.simonrowe.coparent.shared.FamilyPermission.FAMILY_READ;
import static com.simonrowe.coparent.shared.FamilyPermission.LEARNING;
import static com.simonrowe.coparent.shared.FamilyPermission.MEMBERS_READ;
import static com.simonrowe.coparent.shared.FamilyPermission.PARENTS_MANAGE;

import com.simonrowe.coparent.model.FamilyViewer;
import java.util.EnumSet;
import java.util.Set;

/**
 * The one table of who may do what. A role not listed here, or a stored role this code does not
 * recognise, holds nothing.
 */
public final class FamilyGrants {

  /** Everything a co-parent holds: every permission except the primary-only and viewer ones. */
  private static final Set<FamilyPermission> CO_PARENT = EnumSet.complementOf(
      EnumSet.of(PARENTS_MANAGE, COPARENT_INVITE, FAMILY_LEAVE));

  private static final Set<FamilyPermission> PRIMARY = EnumSet.complementOf(
      EnumSet.of(FAMILY_LEAVE));

  /** What every viewer holds, before their two grants. */
  private static final Set<FamilyPermission> VIEWER = EnumSet.of(
      FAMILY_READ, MEMBERS_READ, CHILDREN_READ, LEARNING, CALENDAR_READ, CONTACTS_READ,
      FAMILY_LEAVE);

  private FamilyGrants() {
  }

  /** The permissions a parent row's stored role carries. Unknown roles carry none. */
  public static Set<FamilyPermission> forParentRole(final String role) {
    return FamilyRole.of(role).map(value -> switch (value) {
      case PRIMARY -> copy(PRIMARY);
      case CO_PARENT -> copy(CO_PARENT);
      // A parents row never holds the viewer role; if one did, it gets nothing rather than a
      // viewer's reads, because viewers are only ever read from family_viewers.
      case VIEWER -> EnumSet.noneOf(FamilyPermission.class);
    }).orElseGet(() -> EnumSet.noneOf(FamilyPermission.class));
  }

  /** The permissions a viewer holds: the viewer set, plus whatever their grants switch on. */
  public static Set<FamilyPermission> forViewer(final FamilyViewer.Grants grants) {
    final Set<FamilyPermission> permissions = copy(VIEWER);
    if (grants != null && grants.medicalNotes()) {
      permissions.add(CHILD_MEDICAL_READ);
    }
    if (grants != null && grants.sharedDocuments()) {
      permissions.add(DOCUMENTS_READ_SHARED);
    }
    return permissions;
  }

  private static Set<FamilyPermission> copy(final Set<FamilyPermission> source) {
    return EnumSet.copyOf(source);
  }
}
