package com.simonrowe.coparent.assistant;

import com.simonrowe.coparent.contact.FamilyContactService;
import com.simonrowe.coparent.model.Child;
import com.simonrowe.coparent.model.ContactKind;
import com.simonrowe.coparent.model.FamilyContact;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.FamilyContactRepository;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Component;

/**
 * Quick add's read-only {@code find_contacts} lookup (spec 058): lets the model see who the
 * family already keeps, so a coach's new number becomes an update to the coach rather than a
 * second "Coach Dave".
 *
 * <p>Who, never how: id, kind, name, organisation, role and children. No phone number, email,
 * address, website or note is returned, because matching a person needs none of them and they
 * are someone else's details. Never an archived contact. Scoped to the batch's family, whose
 * membership the caller has already checked.
 */
@Component
public class AssistantContactLookup {

  static final int MAX_RESULTS = 20;
  private static final int MIN_WORD = 2;

  private final FamilyContactRepository contacts;
  private final ChildRepository children;

  public AssistantContactLookup(final FamilyContactRepository contacts,
      final ChildRepository children) {
    this.contacts = contacts;
    this.children = children;
  }

  /**
   * Finds the family's unarchived contacts matching the model's arguments.
   *
   * @param familyId the batch's family
   * @param arguments {@code query} (words to look for in names, organisations, roles and
   *     children's names), {@code childId} and {@code kind}, each optional
   * @return at most {@value #MAX_RESULTS} contacts, best match first
   */
  public List<Map<String, Object>> find(final ObjectId familyId,
      final Map<String, Object> arguments) {
    final Map<String, Object> args = arguments == null ? Map.of() : arguments;
    final Map<ObjectId, String> names = new HashMap<>();
    for (final Child child : children.findByFamilyIdAndDeletedAtIsNull(familyId)) {
      names.put(child.id(), child.fullName() == null ? "" : child.fullName());
    }
    final ObjectId childId = args.get("childId") instanceof String id && ObjectId.isValid(id)
        ? new ObjectId(id) : null;
    final ContactKind kind = kind(args.get("kind"));
    final List<String> words = words(args.get("query") instanceof String query ? query : "");
    return contacts.findByFamilyIdAndArchivedAtIsNull(familyId).stream()
        .sorted(FamilyContactService.PAGE_ORDER)
        .filter(contact -> childId == null || contact.childIds().isEmpty()
            || contact.childIds().contains(childId))
        .filter(contact -> kind == null || contact.kind() == kind)
        .map(contact -> Map.entry(contact, score(contact, words, names)))
        .filter(entry -> words.isEmpty() || entry.getValue() > 0)
        .sorted(Comparator.comparingInt((Map.Entry<FamilyContact, Integer> e) -> e.getValue())
            .reversed())
        .limit(MAX_RESULTS)
        .map(entry -> describe(entry.getKey()))
        .toList();
  }

  private static int score(final FamilyContact contact, final List<String> words,
      final Map<ObjectId, String> names) {
    final StringBuilder text = new StringBuilder(contact.name())
        .append(' ').append(Objects.toString(contact.organisation(), ""))
        .append(' ').append(Objects.toString(contact.role(), ""))
        .append(' ').append(contact.kind().name());
    contact.childIds().forEach(id -> text.append(' ').append(names.getOrDefault(id, "")));
    final List<String> haystack = words(text.toString());
    return (int) words.stream().filter(word -> haystack.stream()
        .anyMatch(candidate -> candidate.startsWith(word))).count();
  }

  private static Map<String, Object> describe(final FamilyContact contact) {
    final Map<String, Object> result = new LinkedHashMap<>();
    result.put("id", contact.id().toHexString());
    result.put("kind", contact.kind().name());
    result.put("name", contact.name());
    result.put("organisation", contact.organisation());
    result.put("role", contact.role());
    result.put("childIds", contact.childIds().stream().map(ObjectId::toHexString).toList());
    return result;
  }

  private static ContactKind kind(final Object value) {
    if (!(value instanceof String text) || text.isBlank()) {
      return null;
    }
    try {
      return ContactKind.valueOf(text.strip().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException unknown) {
      return null;
    }
  }

  /** Lower-cased words, possessives dropped, split on anything that is not a letter or digit. */
  private static List<String> words(final String text) {
    return Arrays.stream(text.toLowerCase(Locale.ROOT).replace("'s", "").replace("’s", "")
            .split("[^\\p{L}\\p{N}]++"))
        .filter(word -> word.length() >= MIN_WORD)
        .toList();
  }
}
