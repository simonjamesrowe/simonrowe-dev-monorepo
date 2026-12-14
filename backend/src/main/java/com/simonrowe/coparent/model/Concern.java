package com.simonrowe.coparent.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One entry in a parent's private concerns log: something that worried them about the
 * children, written down with when it happened, and the evidence for it.
 *
 * <p><b>Private to its author, always.</b> Every read and write is keyed on
 * {@code authorParentId}; there is no family-wide query, and nothing shares an entry with the
 * other parent or a family viewer. {@code recordedAt} is set by the server once and never
 * changes. An edit keeps the words it replaced in {@code revisions}, with the time they were
 * replaced, so the original stays readable however often an entry is corrected.
 */
@Document(Concern.COLLECTION)
public record Concern(
    @Id ObjectId id,
    ObjectId familyId,
    ObjectId authorParentId,
    Content content,
    List<Evidence> evidence,
    List<Revision> revisions,
    Instant recordedAt,
    Instant updatedAt,
    Instant deletedAt,
    long version
) {
  public static final String COLLECTION = "concerns";

  public Concern {
    evidence = evidence == null ? List.of() : List.copyOf(evidence);
    revisions = revisions == null ? List.of() : List.copyOf(revisions);
  }

  /**
   * What the parent wrote. {@code occurredTime} is {@code HH:mm} or null, and
   * {@code timeApproximate} says it is "about" that time. {@code custodyParentId} is who had the
   * children then, usually filled in from the custody calendar. {@code source} is how the parent
   * knows: {@code SAW}, {@code CHILD_TOLD} or {@code SOMEONE_ELSE}.
   */
  public record Content(
      LocalDate occurredOn,
      String occurredTime,
      boolean timeApproximate,
      List<ObjectId> childIds,
      String category,
      ObjectId custodyParentId,
      String source,
      String title,
      String whatHappened,
      String childWords,
      String actionTaken
  ) {
    public Content {
      childIds = childIds == null ? List.of() : List.copyOf(childIds);
    }
  }

  /**
   * A file kept as evidence. {@code sha256} is taken from the bytes on upload, so a copy shown
   * later can be checked against it. A removed file stays on disk and in this list with
   * {@code removedAt} set: removing hides it, it never destroys it.
   */
  public record Evidence(
      ObjectId id,
      String fileName,
      String mimeType,
      long size,
      String sha256,
      Instant uploadedAt,
      Instant removedAt
  ) {
  }

  /** The words an edit replaced, and when it replaced them. */
  public record Revision(Instant replacedAt, Content content) {
  }
}
