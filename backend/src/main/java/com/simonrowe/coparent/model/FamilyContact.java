package com.simonrowe.coparent.model;

import java.time.Instant;
import java.util.List;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Someone the family needs to reach about the children (spec 058): the school office, a tutor,
 * the football coach, the childminder, the GP. Shared by the family exactly as documents are:
 * both parents see every contact, either may change it, and archiving hides it without deleting.
 *
 * <p>{@link #version} increases on every write and every change is guarded on it, so a
 * concurrent edit by the other parent loses with a 409 instead of overwriting.
 *
 * @param id the contact's id
 * @param familyId the family it belongs to; every query is scoped to it
 * @param childIds the children it is for; empty means the whole family
 * @param kind which group it is shown under
 * @param name the person or the place, 1 to 120 characters
 * @param organisation the school, club or practice, or null
 * @param role what they do for the children ("Class teacher"), or null
 * @param phones up to five phone numbers, the first being the one Quick add updates
 * @param emails up to five email addresses, the first being the one Quick add updates
 * @param address a postal address, or null
 * @param website an http or https address, or null
 * @param note an optional note, up to 1,000 characters
 * @param archivedAt when it was archived, or null
 * @param archivedBy the parent who archived it
 * @param createdBy the parent who added it
 * @param createdAt when
 * @param updatedAt when it last changed
 * @param version the optimistic concurrency guard
 */
@Document(FamilyContact.COLLECTION)
public record FamilyContact(
    @Id ObjectId id,
    ObjectId familyId,
    List<ObjectId> childIds,
    ContactKind kind,
    String name,
    String organisation,
    String role,
    List<ContactMethod> phones,
    List<ContactMethod> emails,
    String address,
    String website,
    String note,
    Instant archivedAt,
    ObjectId archivedBy,
    ObjectId createdBy,
    Instant createdAt,
    Instant updatedAt,
    long version
) {
  public static final String COLLECTION = "contacts";

  public FamilyContact {
    childIds = childIds == null ? List.of() : List.copyOf(childIds);
    phones = phones == null ? List.of() : List.copyOf(phones);
    emails = emails == null ? List.of() : List.copyOf(emails);
  }
}
