package com.simonrowe.coparent.concern;

import com.simonrowe.coparent.model.Concern;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.FamilyPermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * A parent's private concerns log: writing an entry down, correcting it, attaching evidence,
 * and reading it back.
 *
 * <p><b>Every query names the author.</b> The acting parent comes from
 * {@link CoparentAccessPolicy#requireParent}, and every read and write is filtered on
 * {@code authorParentId} equal to them, so another parent's entry is simply not found (404,
 * never 403, so its existence is not disclosed either). There is no family-wide read and no
 * method that takes an author from the caller. Viewers never hold
 * {@link FamilyPermission#CONCERNS}.
 *
 * <p><b>Nothing here writes to the family's audit log</b>, which records the entity and the
 * actor. Even that much would tell a reader of the audit trail that a concern exists.
 *
 * <p>Corrections are allowed at any time, and never lose words: an edit pushes the content it
 * replaces into {@code revisions}, with the time, in the same guarded write. Deleting hides an
 * entry; removing a file hides the file. Neither deletes anything on disk.
 */
@Service
public class ConcernService {

  public static final int MAX_TITLE = 120;
  public static final int MAX_WHAT_HAPPENED = 10_000;
  public static final int MAX_CHILD_WORDS = 4_000;
  public static final int MAX_ACTION_TAKEN = 4_000;
  public static final int MAX_CATEGORY = 40;
  /** Files an entry may hold, counting removed ones, which stay listed. */
  public static final int MAX_EVIDENCE = 40;
  /** Entries before this are refused as typos ("0026"), not history. */
  public static final LocalDate EARLIEST = LocalDate.of(2000, 1, 1);
  public static final Set<String> SOURCES = Set.of("SAW", "CHILD_TOLD", "SOMEONE_ELSE");
  /**
   * The categories the page offers, by key. A parent may also type their own, so the stored
   * value is free text; Quick add proposes only these.
   */
  public static final List<String> CATEGORIES = List.of("SUPERVISION_SAFETY", "HEALTH",
      "SCHOOL", "HANDOVER_CONTACT", "COMMUNICATION", "WELLBEING");
  /** Who may be named as having had the children: anyone the calendar can name, or did. */
  static final List<String> CUSTODY_PARENT_STATUSES = List.of("active", "invited", "uninvited");
  /** Newest happening first; two on one day by when they were written down. */
  static final Comparator<Concern> LOG_ORDER = Comparator
      .comparing((Concern concern) -> concern.content().occurredOn()).reversed()
      .thenComparing(concern -> concern.content().occurredTime(),
          Comparator.nullsLast(Comparator.<String>reverseOrder()))
      .thenComparing(Concern::recordedAt, Comparator.reverseOrder());

  private static final Pattern TIME = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");
  private static final String NOT_FOUND = "Concern not found";
  private static final String STALE = "This entry has changed. Reload it and try again.";
  private static final ZoneId LONDON = ZoneId.of("Europe/London");

  private final ChildRepository children;
  private final ParentRepository parents;
  private final CoparentAccessPolicy access;
  private final ConcernEvidenceStore store;
  private final MongoTemplate mongoTemplate;
  private final Clock clock;

  /**
   * What a parent writes. Mirrors {@link Concern.Content}, before validation.
   *
   * @param occurredOn the day it happened
   * @param occurredTime {@code HH:mm}, or null
   * @param timeApproximate whether that time is "about"
   * @param childIds the children it concerns
   * @param category a suggested category key, or the parent's own words
   * @param custodyParentId who had the children then, or null
   * @param source how the parent knows: {@link #SOURCES}, or null
   * @param title a short summary
   * @param whatHappened what happened
   * @param childWords what the child said, word for word, or null
   * @param actionTaken what the parent did, or null
   */
  public record ConcernValues(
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
  }

  /** A stored file with its entry, for serving. */
  public record StoredEvidence(Concern.Evidence evidence, byte[] bytes) {

    @Override
    public boolean equals(final Object other) {
      return other instanceof StoredEvidence that
          && Objects.equals(evidence, that.evidence)
          && java.util.Arrays.equals(bytes, that.bytes);
    }

    @Override
    public int hashCode() {
      return 31 * Objects.hashCode(evidence) + java.util.Arrays.hashCode(bytes);
    }

    @Override
    public String toString() {
      return "StoredEvidence[evidence=%s, bytes=<%d bytes>]"
          .formatted(evidence, bytes == null ? 0 : bytes.length);
    }
  }

  @Autowired
  public ConcernService(
      final ChildRepository children,
      final ParentRepository parents,
      final CoparentAccessPolicy access,
      final ConcernEvidenceStore store,
      @Qualifier("coparentMongoTemplate") final MongoTemplate mongoTemplate) {
    this(children, parents, access, store, mongoTemplate, Clock.systemUTC());
  }

  ConcernService(
      final ChildRepository children,
      final ParentRepository parents,
      final CoparentAccessPolicy access,
      final ConcernEvidenceStore store,
      final MongoTemplate mongoTemplate,
      final Clock clock) {
    this.children = children;
    this.parents = parents;
    this.access = access;
    this.store = store;
    this.mongoTemplate = mongoTemplate;
    this.clock = clock;
  }

  /** The caller's own entries, newest happening first. */
  public List<Concern> list(final ObjectId familyId) {
    final Parent author = author(familyId);
    return mongoTemplate.find(Query.query(mine(familyId, author)), Concern.class).stream()
        .sorted(LOG_ORDER).toList();
  }

  /** One of the caller's own entries. */
  public Concern get(final ObjectId familyId, final ObjectId concernId) {
    return find(familyId, author(familyId), concernId);
  }

  /**
   * Writes an entry, with any evidence. Files are written first and the entry second, so an
   * entry never lists a file that is not on disk; a failed insert discards them again.
   */
  public Concern create(final ObjectId familyId, final ConcernValues values,
      final List<ConcernUploads.Upload> uploads) {
    return insert(familyId, author(familyId), new ObjectId(), values, uploads);
  }

  /**
   * Writes an entry a parent approved in Quick add, under the id the proposal reserved for it.
   * A retried approval whose first attempt saved finds that entry instead of writing a second.
   * Any evidence is added afterwards, from the page, so this takes no files.
   */
  public Concern createFromQuickAdd(final ObjectId familyId, final ConcernValues values,
      final ObjectId concernId) {
    final Parent author = author(familyId);
    final Concern existing = mongoTemplate.findOne(
        Query.query(mine(familyId, author).and("_id").is(concernId)), Concern.class);
    if (existing != null) {
      return existing;
    }
    try {
      return insert(familyId, author, concernId, values, List.of());
    } catch (DuplicateKeyException concurrent) {
      // Two approvals raced; the first one's entry is the one.
      return find(familyId, author, concernId);
    }
  }

  private Concern insert(final ObjectId familyId, final Parent author, final ObjectId concernId,
      final ConcernValues values, final List<ConcernUploads.Upload> uploads) {
    final Concern.Content content = validate(familyId, values);
    final List<ConcernUploads.Upload> checked = uploads == null || uploads.isEmpty()
        ? List.of() : ConcernUploads.check(uploads);
    // Mongo keeps milliseconds; what a write answers must match what a read returns later.
    final Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
    final List<Concern.Evidence> evidence = storeAll(familyId, checked, now);
    try {
      return mongoTemplate.insert(new Concern(concernId, familyId, author.id(), content,
          evidence, List.of(), now, now, null, 1));
    } catch (RuntimeException exception) {
      evidence.forEach(file -> store.discard(familyId, file.id()));
      throw exception;
    }
  }

  /**
   * Corrects an entry, at the version the caller was looking at. The content it replaces is
   * kept in {@code revisions}, in the same write, so no correction can lose the original.
   * {@code recordedAt} never changes.
   */
  public Concern edit(final ObjectId familyId, final ObjectId concernId, final long version,
      final ConcernValues values) {
    final Parent author = author(familyId);
    final Concern.Content content = validate(familyId, values);
    final Concern current = find(familyId, author, concernId);
    if (current.version() != version) {
      throw conflict();
    }
    if (current.content().equals(content)) {
      return current;
    }
    // Mongo keeps milliseconds; what a write answers must match what a read returns later.
    final Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
    return modify(familyId, author, concernId, version, new Update()
        .set("content", content)
        .push("revisions", new Concern.Revision(now, current.content()))
        .set("updatedAt", now)
        .inc("version", 1));
  }

  /** Hides an entry from the log. Nothing is deleted. */
  public void delete(final ObjectId familyId, final ObjectId concernId, final long version) {
    final Parent author = author(familyId);
    find(familyId, author, concernId);
    // Mongo keeps milliseconds; what a write answers must match what a read returns later.
    final Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
    modify(familyId, author, concernId, version, new Update()
        .set("deletedAt", now)
        .set("updatedAt", now)
        .inc("version", 1));
  }

  /** Adds files to an entry. Its words are unchanged, so no revision is kept. */
  public Concern addEvidence(final ObjectId familyId, final ObjectId concernId,
      final long version, final List<ConcernUploads.Upload> uploads) {
    final Parent author = author(familyId);
    final List<ConcernUploads.Upload> checked = ConcernUploads.check(uploads);
    final Concern current = find(familyId, author, concernId);
    if (current.version() != version) {
      throw conflict();
    }
    if (current.evidence().size() + checked.size() > MAX_EVIDENCE) {
      throw badRequest("An entry can hold up to " + MAX_EVIDENCE + " files");
    }
    // Mongo keeps milliseconds; what a write answers must match what a read returns later.
    final Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
    final List<Concern.Evidence> evidence = storeAll(familyId, checked, now);
    try {
      return modify(familyId, author, concernId, version, new Update()
          .push("evidence").each(evidence.toArray())
          .set("updatedAt", now)
          .inc("version", 1));
    } catch (RuntimeException exception) {
      evidence.forEach(file -> store.discard(familyId, file.id()));
      throw exception;
    }
  }

  /** Hides a file. It stays on disk and in the entry, marked removed. */
  public Concern removeEvidence(final ObjectId familyId, final ObjectId concernId,
      final long version, final ObjectId evidenceId) {
    final Parent author = author(familyId);
    final Concern current = find(familyId, author, concernId);
    if (current.version() != version) {
      throw conflict();
    }
    final List<Concern.Evidence> evidence = new ArrayList<>(current.evidence().size());
    boolean found = false;
    // Mongo keeps milliseconds; what a write answers must match what a read returns later.
    final Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
    for (final Concern.Evidence file : current.evidence()) {
      if (file.id().equals(evidenceId) && file.removedAt() == null) {
        found = true;
        evidence.add(new Concern.Evidence(file.id(), file.fileName(), file.mimeType(),
            file.size(), file.sha256(), file.uploadedAt(), now));
      } else {
        evidence.add(file);
      }
    }
    if (!found) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found");
    }
    return modify(familyId, author, concernId, version, new Update()
        .set("evidence", evidence)
        .set("updatedAt", now)
        .inc("version", 1));
  }

  /** A file on one of the caller's own entries, unless it was removed. */
  public StoredEvidence readEvidence(final ObjectId familyId, final ObjectId concernId,
      final ObjectId evidenceId) {
    final Concern concern = find(familyId, author(familyId), concernId);
    final Concern.Evidence file = concern.evidence().stream()
        .filter(candidate -> candidate.id().equals(evidenceId) && candidate.removedAt() == null)
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found"));
    final byte[] bytes = store.read(familyId, file.id())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found"));
    return new StoredEvidence(file, bytes);
  }

  // ---- internals ---------------------------------------------------------------------------

  private Parent author(final ObjectId familyId) {
    return access.requireParent(familyId, FamilyPermission.CONCERNS);
  }

  private static Criteria mine(final ObjectId familyId, final Parent author) {
    return Criteria.where("familyId").is(familyId)
        .and("authorParentId").is(author.id())
        .and("deletedAt").isNull();
  }

  private Concern find(final ObjectId familyId, final Parent author, final ObjectId concernId) {
    final Concern found = mongoTemplate.findOne(
        Query.query(mine(familyId, author).and("_id").is(concernId)), Concern.class);
    if (found == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND);
    }
    return found;
  }

  private Concern modify(final ObjectId familyId, final Parent author, final ObjectId concernId,
      final long version, final Update update) {
    final Concern saved = mongoTemplate.findAndModify(
        Query.query(mine(familyId, author).and("_id").is(concernId).and("version").is(version)),
        update, FindAndModifyOptions.options().returnNew(true), Concern.class);
    if (saved == null) {
      throw conflict();
    }
    return saved;
  }

  private List<Concern.Evidence> storeAll(final ObjectId familyId,
      final List<ConcernUploads.Upload> uploads, final Instant now) {
    final List<Concern.Evidence> stored = new ArrayList<>(uploads.size());
    try {
      for (final ConcernUploads.Upload upload : uploads) {
        final ObjectId fileId = new ObjectId();
        store.store(familyId, fileId, upload.bytes());
        stored.add(new Concern.Evidence(fileId, upload.fileName(), upload.mimeType(),
            upload.bytes().length, sha256(upload.bytes()), now, null));
      }
    } catch (RuntimeException exception) {
      stored.forEach(file -> store.discard(familyId, file.id()));
      throw exception;
    }
    return List.copyOf(stored);
  }

  static String sha256(final byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  // ---- validation --------------------------------------------------------------------------

  private Concern.Content validate(final ObjectId familyId, final ConcernValues values) {
    if (values == null) {
      throw badRequest("Say what happened");
    }
    final LocalDate occurredOn = values.occurredOn();
    if (occurredOn == null) {
      throw badRequest("Say which day it happened");
    }
    // A day ahead of London's today is allowed, so a parent abroad is never refused.
    if (occurredOn.isBefore(EARLIEST)
        || occurredOn.isAfter(LocalDate.now(clock.withZone(LONDON)).plusDays(1))) {
      throw badRequest("That date is in the future, or too long ago");
    }
    final String time = blankToNull(values.occurredTime());
    if (time != null && !TIME.matcher(time).matches()) {
      throw badRequest("Give the time as hours and minutes, like 16:00");
    }
    final List<ObjectId> childIds = values.childIds() == null ? List.of()
        : values.childIds().stream().filter(Objects::nonNull).distinct().toList();
    if (childIds.isEmpty()) {
      throw badRequest("Choose which children this is about");
    }
    if (children.countByIdInAndFamilyIdAndDeletedAtIsNull(childIds, familyId)
        != childIds.size()) {
      throw badRequest("Choose children from this family");
    }
    final ObjectId custodyParentId = values.custodyParentId();
    if (custodyParentId != null && parents.countByIdInAndFamilyIdAndStatusIn(
        List.of(custodyParentId), familyId, CUSTODY_PARENT_STATUSES) != 1) {
      throw badRequest("Choose a parent from this family");
    }
    final String source = blankToNull(values.source());
    if (source != null && !SOURCES.contains(source)) {
      throw badRequest("Say how you know: you saw it, your child told you, or someone else");
    }
    final String title = optional(values.title(), MAX_TITLE, "A summary");
    if (title == null) {
      throw badRequest("Give it a short summary");
    }
    final String whatHappened = optional(values.whatHappened(), MAX_WHAT_HAPPENED,
        "What happened");
    if (whatHappened == null) {
      throw badRequest("Write down what happened");
    }
    return new Concern.Content(occurredOn, time, time != null && values.timeApproximate(),
        sortById(childIds), optional(values.category(), MAX_CATEGORY, "A category"),
        custodyParentId, source, title, whatHappened,
        optional(values.childWords(), MAX_CHILD_WORDS, "Their words"),
        optional(values.actionTaken(), MAX_ACTION_TAKEN, "What you did"));
  }

  /** A stable order, so an edit that only re-ticks the same children is no change. */
  private static List<ObjectId> sortById(final List<ObjectId> ids) {
    return ids.stream().sorted().toList();
  }

  private static String blankToNull(final String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static String optional(final String value, final int max, final String what) {
    final String clean = blankToNull(value);
    if (clean != null && clean.length() > max) {
      throw badRequest("%s can be up to %,d characters".formatted(what, max));
    }
    return clean;
  }

  private static ResponseStatusException badRequest(final String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  private static ResponseStatusException conflict() {
    return new ResponseStatusException(HttpStatus.CONFLICT, STALE);
  }
}
