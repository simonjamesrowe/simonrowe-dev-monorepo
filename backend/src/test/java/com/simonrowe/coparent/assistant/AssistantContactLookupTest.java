package com.simonrowe.coparent.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.simonrowe.coparent.model.Child;
import com.simonrowe.coparent.model.ContactKind;
import com.simonrowe.coparent.model.ContactMethod;
import com.simonrowe.coparent.model.FamilyContact;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.FamilyContactRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

class AssistantContactLookupTest {

  private static final Instant NOW = Instant.parse("2026-11-01T10:00:00Z");
  private final ObjectId familyId = new ObjectId();
  private final ObjectId mia = new ObjectId();
  private final ObjectId leo = new ObjectId();
  private final FamilyContactRepository contacts = mock(FamilyContactRepository.class);
  private final ChildRepository children = mock(ChildRepository.class);
  private final AssistantContactLookup lookup = new AssistantContactLookup(contacts, children);
  private final FamilyContact miaCoach = contact("Coach Dave", "Hilly Fields FC",
      ContactKind.ACTIVITY, mia);
  private final FamilyContact leoCoach = contact("Coach Sam", "Swim school",
      ContactKind.ACTIVITY, leo);
  private final FamilyContact gp = contact("GP surgery", "Example Practice",
      ContactKind.HEALTH, null);

  AssistantContactLookupTest() {
    when(children.findByFamilyIdAndDeletedAtIsNull(familyId)).thenReturn(List.of(
        new Child(mia, familyId, "Mia Taylor", LocalDate.of(2018, 3, 1), null, null, null, null,
            NOW, NOW),
        new Child(leo, familyId, "Leo Taylor", LocalDate.of(2021, 1, 1), null, null, null, null,
            NOW, NOW)));
    when(contacts.findByFamilyIdAndArchivedAtIsNull(familyId))
        .thenReturn(List.of(gp, leoCoach, miaCoach));
  }

  @Test
  void ranksTheBestMatchFirstAndSaysWhoButNeverHowToReachThem() {
    final List<Map<String, Object>> found = lookup.find(familyId,
        Map.of("query", "Mia's football coach"));

    assertThat(found).extracting(result -> result.get("id"))
        .containsExactly(miaCoach.id().toHexString(), leoCoach.id().toHexString());
    assertThat(found.getFirst())
        .containsOnlyKeys("id", "kind", "name", "organisation", "role", "childIds")
        .containsEntry("name", "Coach Dave").containsEntry("kind", "ACTIVITY");
    assertThat(found.toString()).doesNotContain("07700").doesNotContain("@");
  }

  @Test
  void filtersByChildAndKindAndListsEverythingWithNoQuery() {
    final Map<String, Object> args = new HashMap<>();
    args.put("query", null);
    args.put("childId", mia.toHexString());
    args.put("kind", null);
    assertThat(lookup.find(familyId, args)).extracting(result -> result.get("name"))
        .as("a whole-family contact belongs to every child, in the page's order")
        .containsExactly("GP surgery", "Coach Dave");
    assertThat(lookup.find(familyId, Map.of("kind", "health")))
        .extracting(result -> result.get("name")).containsExactly("GP surgery");
    assertThat(lookup.find(familyId, Map.of("kind", "nonsense"))).hasSize(3);
    assertThat(lookup.find(familyId, null)).hasSize(3);
    assertThat(lookup.find(familyId, Map.of("query", "dentist"))).isEmpty();
  }

  private FamilyContact contact(final String name, final String organisation,
      final ContactKind kind, final ObjectId child) {
    return new FamilyContact(new ObjectId(), familyId,
        child == null ? List.of() : List.of(child), kind, name, organisation, null,
        List.of(new ContactMethod("Mobile", "07700 900123")),
        List.of(new ContactMethod(null, "someone@example.com")), "1 Example Road", null, null,
        null, null, new ObjectId(), NOW, NOW, 1);
  }
}
