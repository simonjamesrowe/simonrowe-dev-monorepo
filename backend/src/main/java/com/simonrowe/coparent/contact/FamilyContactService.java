package com.simonrowe.coparent.contact;

import com.simonrowe.coparent.model.AuditRecord;
import com.simonrowe.coparent.model.ContactKind;
import com.simonrowe.coparent.model.ContactMethod;
import com.simonrowe.coparent.model.FamilyContact;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.AuditRepository;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.CoparentAuditService;
import com.simonrowe.coparent.persistence.FamilyContactRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.FamilyMember;
import com.simonrowe.coparent.shared.FamilyPermission;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.FindAndReplaceOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * The family's contacts (spec 058): adding, editing, archiving and restoring.
 *
 * <p>Shared exactly as documents are. Either active parent may do anything here, a contact can
 * be added before the co-parent has joined, and nothing is ever deleted: archiving hides a
 * contact and either parent can restore it. Every write is guarded on the {@code version} the
 * caller was looking at, so a concurrent change loses with a 409 rather than overwriting the
 * other parent's. No email is sent about contacts: a new phone number is not news.
 *
 * <p>Every change writes an audit record naming the acting parent and the contact's kind, never
 * its name, numbers or addresses, and those records are the drawer's history.
 */
@Service
public class FamilyContactService {

  public static final int MAX_NAME = 120;
  public static final int MAX_ORGANISATION = 120;
  public static final int MAX_ROLE = 80;
  public static final int MAX_LABEL = 30;
  public static final int MAX_METHODS = 5;
  public static final int MAX_PHONE = 30;
  public static final int MIN_PHONE_DIGITS = 3;
  public static final int MAX_EMAIL = 254;
  public static final int MAX_ADDRESS = 300;
  public static final int MAX_WEBSITE = 300;
  public static final int MAX_NOTE = 1000;
  /** The page's order: kind as declared, then name ignoring case. */
  public static final Comparator<FamilyContact> PAGE_ORDER = Comparator
      .comparing(FamilyContact::kind)
      .thenComparing(contact -> contact.name().toLowerCase(Locale.ROOT))
      .thenComparing(FamilyContact::id);
  static final String ENTITY = "contact";
  private static final String STALE = "This contact has changed. Reload it and try again.";
  private static final String PHONE_PUNCTUATION = "+()-. ";

  private final FamilyContactRepository contacts;
  private final ChildRepository children;
  private final AuditRepository auditRecords;
  private final CoparentAccessPolicy access;
  private final CoparentAuditService audits;
  private final MongoTemplate mongoTemplate;
  private final Clock clock;

  /**
   * What a parent sets on a contact.
   *
   * @param childIds the children it is for; empty for the whole family
   * @param kind its kind
   * @param name the person or place
   * @param organisation the school, club or practice, or null
   * @param role what they do, or null
   * @param phones phone numbers
   * @param emails email addresses
   * @param address a postal address, or null
   * @param website a website, or null
   * @param note a note, or null
   */
  public record ContactValues(
      List<ObjectId> childIds,
      ContactKind kind,
      String name,
      String organisation,
      String role,
      List<ContactMethod> phones,
      List<ContactMethod> emails,
      String address,
      String website,
      String note
  ) {

    /** These values as they stand on an existing contact. */
    public static ContactValues of(final FamilyContact contact) {
      return new ContactValues(contact.childIds(), contact.kind(), contact.name(),
          contact.organisation(), contact.role(), contact.phones(), contact.emails(),
          contact.address(), contact.website(), contact.note());
    }
  }

  /** One line of a contact's history, oldest first. */
  public record HistoryItem(String action, ObjectId parentId, Instant at) {
  }

  /** A contact with its history, for the drawer. */
  public record Detail(FamilyContact contact, List<HistoryItem> history) {
  }

  /** The audited actions, as they appear in a contact's history. */
  public enum Action {
    CREATED, EDITED, ARCHIVED, RESTORED
  }

  @Autowired
  public FamilyContactService(
      final FamilyContactRepository contacts,
      final ChildRepository children,
      final AuditRepository auditRecords,
      final CoparentAccessPolicy access,
      final CoparentAuditService audits,
      @Qualifier("coparentMongoTemplate") final MongoTemplate mongoTemplate) {
    this(contacts, children, auditRecords, access, audits, mongoTemplate, Clock.systemUTC());
  }

  FamilyContactService(
      final FamilyContactRepository contacts,
      final ChildRepository children,
      final AuditRepository auditRecords,
      final CoparentAccessPolicy access,
      final CoparentAuditService audits,
      final MongoTemplate mongoTemplate,
      final Clock clock) {
    this.contacts = contacts;
    this.children = children;
    this.auditRecords = auditRecords;
    this.access = access;
    this.audits = audits;
    this.mongoTemplate = mongoTemplate;
    this.clock = clock;
  }

  /**
   * The family's contacts in the page's order: by kind, then by name. Unarchived, or with
   * {@code archived} only the archived ones.
   */
  public List<FamilyContact> list(final ObjectId familyId, final boolean archived) {
    final FamilyMember member = access.require(familyId, FamilyPermission.CONTACTS_READ);
    if (archived && !member.can(FamilyPermission.ARCHIVE_READ)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,
          "You do not have access to this part of the family");
    }
    final List<FamilyContact> found = archived
        ? contacts.findByFamilyIdAndArchivedAtIsNotNull(familyId)
        : contacts.findByFamilyIdAndArchivedAtIsNull(familyId);
    return found.stream().sorted(PAGE_ORDER).toList();
  }

  /**
   * One contact with its history. A member without {@code ARCHIVE_READ} cannot open an archived
   * contact, and one without {@code HISTORY_READ} gets no history.
   */
  public Detail get(final ObjectId familyId, final ObjectId contactId) {
    final FamilyMember member = access.require(familyId, FamilyPermission.CONTACTS_READ);
    final FamilyContact contact = find(familyId, contactId);
    if (contact.archivedAt() != null && !member.can(FamilyPermission.ARCHIVE_READ)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Contact not found");
    }
    return new Detail(contact,
        member.can(FamilyPermission.HISTORY_READ) ? history(contact) : List.of());
  }

  /** Adds a contact. */
  public FamilyContact create(final ObjectId familyId, final ContactValues values) {
    return insert(familyId, values, new ObjectId());
  }

  /**
   * Adds a contact from an approved Quick add card, under an id the card chose. The id is the
   * action's operation id, so an approval retried after a crash finds the contact its first
   * attempt created rather than adding a second: the caller looks it up first, and an insert
   * racing another one fails on the primary key.
   */
  public FamilyContact createFromQuickAdd(final ObjectId familyId, final ContactValues values,
      final ObjectId contactId) {
    return insert(familyId, values, Objects.requireNonNull(contactId, "contactId"));
  }

  private FamilyContact insert(final ObjectId familyId, final ContactValues values,
      final ObjectId contactId) {
    final Parent actor = access.requireParent(familyId, FamilyPermission.CONTACTS_EDIT);
    final ContactValues clean = validate(familyId, values);
    final Instant now = clock.instant();
    final FamilyContact saved = mongoTemplate.insert(new FamilyContact(contactId, familyId,
        clean.childIds(), clean.kind(), clean.name(), clean.organisation(), clean.role(),
        clean.phones(), clean.emails(), clean.address(), clean.website(), clean.note(), null,
        null, actor.id(), now, now, 1));
    audit(saved, actor, Action.CREATED);
    return saved;
  }

  /** Changes a contact's details, at the version the caller was looking at. */
  public FamilyContact edit(final ObjectId familyId, final ObjectId contactId,
      final long version, final ContactValues values) {
    final Parent actor = access.requireParent(familyId, FamilyPermission.CONTACTS_EDIT);
    final ContactValues clean = validate(familyId, values);
    final FamilyContact current = current(familyId, contactId, version);
    if (current.archivedAt() != null) {
      throw conflict("Restore this contact before editing it");
    }
    final FamilyContact saved = replace(current, new FamilyContact(current.id(),
        current.familyId(), clean.childIds(), clean.kind(), clean.name(), clean.organisation(),
        clean.role(), clean.phones(), clean.emails(), clean.address(), clean.website(),
        clean.note(), null, null, current.createdBy(), current.createdAt(), clock.instant(),
        current.version() + 1));
    audit(saved, actor, Action.EDITED);
    return saved;
  }

  /** Hides a contact. Either parent may; nothing is deleted. */
  public FamilyContact archive(final ObjectId familyId, final ObjectId contactId,
      final long version) {
    final Parent actor = access.requireParent(familyId, FamilyPermission.CONTACTS_EDIT);
    final FamilyContact current = current(familyId, contactId, version);
    if (current.archivedAt() != null) {
      throw conflict("This contact is already archived");
    }
    final Instant now = clock.instant();
    final FamilyContact saved = replace(current, withArchive(current, now, actor.id(), now));
    audit(saved, actor, Action.ARCHIVED);
    return saved;
  }

  /** Puts an archived contact back. Either parent may, whoever archived it. */
  public FamilyContact restore(final ObjectId familyId, final ObjectId contactId,
      final long version) {
    final Parent actor = access.requireParent(familyId, FamilyPermission.CONTACTS_EDIT);
    final FamilyContact current = current(familyId, contactId, version);
    if (current.archivedAt() == null) {
      throw conflict("This contact is not archived");
    }
    final FamilyContact saved = replace(current, withArchive(current, null, null,
        clock.instant()));
    audit(saved, actor, Action.RESTORED);
    return saved;
  }

  // ---- validation --------------------------------------------------------------------------

  private ContactValues validate(final ObjectId familyId, final ContactValues values) {
    if (values == null) {
      throw badRequest("The contact's details are required");
    }
    final String name = optional(values.name(), MAX_NAME, "A name");
    if (name == null) {
      throw badRequest("Give the contact a name of up to " + MAX_NAME + " characters");
    }
    if (values.kind() == null) {
      throw badRequest("Choose what kind of contact this is");
    }
    final String organisation = optional(values.organisation(), MAX_ORGANISATION,
        "An organisation");
    final String role = optional(values.role(), MAX_ROLE, "A role");
    final String address = optional(values.address(), MAX_ADDRESS, "An address");
    final String note = optional(values.note(), MAX_NOTE, "A note");
    final String website = website(values.website());
    final List<ContactMethod> phones = methods(values.phones(), "phone number",
        FamilyContactService::phone);
    final List<ContactMethod> emails = methods(values.emails(), "email address",
        FamilyContactService::email);
    if (phones.isEmpty() && emails.isEmpty() && address == null && website == null) {
      throw badRequest("Add a phone number, email, address or website");
    }
    final List<ObjectId> childIds = values.childIds() == null ? List.of()
        : values.childIds().stream().filter(Objects::nonNull).distinct().toList();
    if (!childIds.isEmpty()
        && children.countByIdInAndFamilyIdAndDeletedAtIsNull(childIds, familyId)
        != childIds.size()) {
      throw badRequest("Choose children from this family");
    }
    return new ContactValues(childIds, values.kind(), name, organisation, role, phones, emails,
        address, website, note);
  }

  private static String optional(final String value, final int max, final String what) {
    if (value == null || value.isBlank()) {
      return null;
    }
    final String clean = value.strip();
    if (clean.length() > max) {
      throw badRequest("%s can be up to %d characters".formatted(what, max));
    }
    return clean;
  }

  private static List<ContactMethod> methods(final List<ContactMethod> values, final String what,
      final java.util.function.UnaryOperator<String> check) {
    if (values == null) {
      return List.of();
    }
    final List<ContactMethod> clean = new ArrayList<>();
    for (final ContactMethod method : values) {
      if (method == null || method.value() == null || method.value().isBlank()) {
        continue;
      }
      final String value = check.apply(method.value().strip());
      if (clean.stream().anyMatch(existing -> existing.value().equalsIgnoreCase(value))) {
        continue;
      }
      clean.add(new ContactMethod(optional(method.label(), MAX_LABEL, "A label"), value));
    }
    if (clean.size() > MAX_METHODS) {
      throw badRequest("A contact can have up to %d of each: remove a %s".formatted(MAX_METHODS,
          what));
    }
    return List.copyOf(clean);
  }

  /**
   * A phone number as written: digits, spaces and {@code + ( ) - .} only, with at least three
   * digits. Checked a character at a time, so no input can make the check expensive.
   */
  public static String phone(final String value) {
    if (value.length() > MAX_PHONE) {
      throw badRequest("A phone number can be up to " + MAX_PHONE + " characters");
    }
    int digits = 0;
    for (int i = 0; i < value.length(); i++) {
      final char c = value.charAt(i);
      if (c >= '0' && c <= '9') {
        digits++;
      } else if (PHONE_PUNCTUATION.indexOf(c) < 0) {
        throw badRequest("Use only digits, spaces and + ( ) - . in a phone number");
      }
    }
    if (digits < MIN_PHONE_DIGITS) {
      throw badRequest("That phone number is too short");
    }
    return value;
  }

  /**
   * An email address: something, one {@code @}, then a domain with a dot that neither starts
   * nor ends it, and no spaces or characters that would break a {@code mailto:} link. A loose
   * check by design: the parent is copying an address someone gave them.
   */
  public static String email(final String value) {
    if (value.length() > MAX_EMAIL) {
      throw badRequest("An email address can be up to " + MAX_EMAIL + " characters");
    }
    final int at = value.indexOf('@');
    final String domain = at < 0 ? "" : value.substring(at + 1);
    final boolean shaped = at > 0 && value.indexOf('@', at + 1) < 0
        && domain.indexOf('.') > 0 && !domain.endsWith(".")
        && value.chars().noneMatch(c -> c <= ' ' || "<>()[],;:\"\\?&=#%".indexOf(c) >= 0);
    if (!shaped) {
      throw badRequest("That doesn't look like an email address");
    }
    return value;
  }

  /**
   * A website: an {@code http} or {@code https} address with a host, decided by parsing, never
   * by prefix. A bare {@code club.example} is taken to mean {@code https://club.example}.
   */
  public static String website(final String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    final String trimmed = value.strip();
    final String href = trimmed.contains("://") ? trimmed : "https://" + trimmed;
    if (href.length() > MAX_WEBSITE) {
      throw badRequest("A website can be up to " + MAX_WEBSITE + " characters");
    }
    final boolean clean = href.chars().noneMatch(c -> c <= ' ' || c == '\\' || c == 0x7f);
    final URI uri;
    try {
      uri = clean ? new URI(href) : null;
    } catch (URISyntaxException invalid) {
      throw badRequest("That doesn't look like a website address");
    }
    final String scheme = uri == null ? null : uri.getScheme();
    if (uri == null || scheme == null
        || !Set.of("http", "https").contains(scheme.toLowerCase(Locale.ROOT))
        || uri.getHost() == null || uri.getHost().indexOf('.') < 0
        || uri.getRawUserInfo() != null) {
      throw badRequest("That doesn't look like a website address");
    }
    return href;
  }

  // ---- persistence -------------------------------------------------------------------------

  private FamilyContact find(final ObjectId familyId, final ObjectId contactId) {
    return contacts.findByIdAndFamilyId(contactId, familyId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "Contact not found"));
  }

  private FamilyContact current(final ObjectId familyId, final ObjectId contactId,
      final long version) {
    final FamilyContact current = find(familyId, contactId);
    if (current.version() != version) {
      throw conflict(STALE);
    }
    return current;
  }

  /** Writes {@code next} only if nobody else has written since {@code current} was read. */
  private FamilyContact replace(final FamilyContact current, final FamilyContact next) {
    final FamilyContact saved = mongoTemplate.findAndReplace(
        Query.query(Criteria.where("_id").is(current.id())
            .and("familyId").is(current.familyId())
            .and("version").is(current.version())),
        next, FindAndReplaceOptions.options().returnNew());
    if (saved == null) {
      throw conflict(STALE);
    }
    return saved;
  }

  private List<HistoryItem> history(final FamilyContact contact) {
    final Set<String> actions = Arrays.stream(Action.values()).map(Enum::name)
        .collect(Collectors.toUnmodifiableSet());
    return auditRecords.findByFamilyIdAndEntityTypeAndEntityIdOrderByTimestampAsc(
            contact.familyId(), ENTITY, contact.id().toHexString()).stream()
        .filter(record -> actions.contains(record.action()))
        .map(FamilyContactService::historyItem)
        .toList();
  }

  private static HistoryItem historyItem(final AuditRecord record) {
    final Object parent = record.changes().get("parentId");
    final ObjectId parentId = parent instanceof String hex && ObjectId.isValid(hex)
        ? new ObjectId(hex) : null;
    return new HistoryItem(record.action(), parentId, record.timestamp());
  }

  private void audit(final FamilyContact contact, final Parent actor, final Action action) {
    // The acting parent and the kind only: a name, number or address is personal data about
    // someone outside the family, and the audit log does not need it.
    final Map<String, Object> changes = new LinkedHashMap<>();
    changes.put("parentId", actor.id().toHexString());
    changes.put("kind", contact.kind().name());
    audits.record(contact.familyId(), ENTITY, contact.id(), action.name(), changes);
  }

  private static FamilyContact withArchive(final FamilyContact current,
      final Instant archivedAt, final ObjectId archivedBy, final Instant now) {
    return new FamilyContact(current.id(), current.familyId(), current.childIds(),
        current.kind(), current.name(), current.organisation(), current.role(), current.phones(),
        current.emails(), current.address(), current.website(), current.note(), archivedAt,
        archivedBy, current.createdBy(), current.createdAt(), now, current.version() + 1);
  }

  private static ResponseStatusException badRequest(final String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  private static ResponseStatusException conflict(final String message) {
    return new ResponseStatusException(HttpStatus.CONFLICT, message);
  }
}
