package com.simonrowe.coparent.model;

import java.time.Instant;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Someone outside the couple, such as a grandparent, whom a parent invited to view the family.
 *
 * <p>Deliberately not a row in {@code parents}: every query over parents (custody, expense
 * couples, message and reminder recipients, Quick add's parent lists) stays correct with a
 * viewer in the family because it never sees one.
 *
 * <p>One row per family and email, ever. Removing a viewer marks the row {@code removed};
 * inviting the same address again reuses it with fresh grants.
 */
@Document("family_viewers")
public record FamilyViewer(
    @Id ObjectId id,
    ObjectId familyId,
    String auth0Id,
    String email,
    String fullName,
    String relationship,
    String status,
    Grants grants,
    ObjectId invitedBy,
    Instant acceptedAt,
    Instant removedAt,
    ObjectId removedBy,
    Instant createdAt,
    Instant updatedAt
) {

  public static final String INVITED = "invited";
  public static final String ACTIVE = "active";
  public static final String REMOVED = "removed";

  /** The two things a viewer sees only when a parent switches them on. Both default off. */
  public record Grants(boolean medicalNotes, boolean sharedDocuments) {

    public static final Grants NONE = new Grants(false, false);
  }

  /** The grants, never null. */
  @Override
  public Grants grants() {
    return grants == null ? Grants.NONE : grants;
  }
}
