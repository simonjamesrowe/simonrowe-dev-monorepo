package com.simonrowe.coparent.assistant;

import com.simonrowe.coparent.model.CalendarEvent;
import com.simonrowe.coparent.model.Expense;
import com.simonrowe.coparent.model.Family;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.ConversationRepository;
import com.simonrowe.coparent.persistence.EventCategoryRepository;
import com.simonrowe.coparent.persistence.EventRepository;
import com.simonrowe.coparent.persistence.ExpenseRepository;
import com.simonrowe.coparent.persistence.FamilyRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import com.simonrowe.coparent.persistence.ScheduleChangeRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.FamilyPermission;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Builds the deliberately minimal, family-scoped context supplied to inference. */
@Component
public class AssistantContextFactory {

  private static final int MAX_EVENTS = 500;
  private static final int MAX_EXPENSES = 100;

  private final CoparentAccessPolicy access;
  private final FamilyRepository families;
  private final ParentRepository parents;
  private final ChildRepository children;
  private final EventCategoryRepository categories;
  private final EventRepository events;
  private final ScheduleChangeRepository changes;
  private final ConversationRepository conversations;
  private final ExpenseRepository expenses;
  private final ObjectMapper objectMapper = new ObjectMapper();
  private final Clock clock;

  /** Creates the context factory using the application clock. */
  @Autowired
  public AssistantContextFactory(
      final CoparentAccessPolicy access,
      final FamilyRepository families,
      final ParentRepository parents,
      final ChildRepository children,
      final EventCategoryRepository categories,
      final EventRepository events,
      final ScheduleChangeRepository changes,
      final ConversationRepository conversations,
      final ExpenseRepository expenses) {
    this(access, families, parents, children, categories, events, changes, conversations,
        expenses, Clock.systemUTC());
  }

  AssistantContextFactory(
      final CoparentAccessPolicy access,
      final FamilyRepository families,
      final ParentRepository parents,
      final ChildRepository children,
      final EventCategoryRepository categories,
      final EventRepository events,
      final ScheduleChangeRepository changes,
      final ConversationRepository conversations,
      final ExpenseRepository expenses,
      final Clock clock) {
    this.access = access;
    this.families = families;
    this.parents = parents;
    this.children = children;
    this.categories = categories;
    this.events = events;
    this.changes = changes;
    this.conversations = conversations;
    this.expenses = expenses;
    this.clock = clock;
  }

  /** Authorises the family and serialises only the context fields approved for model use. */
  public Context build(final ObjectId familyId) {
    final Parent actor = access.requireParent(familyId, FamilyPermission.ASSISTANT);
    final Family family = families.findByIdAndDeletedAtIsNull(familyId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Family not found"));
    final ZoneId zone = safeZone(family.timeZone());
    final Instant now = clock.instant();
    final Instant earliest = ZonedDateTime.ofInstant(now, zone).minusDays(90).toInstant();
    final Instant latest = ZonedDateTime.ofInstant(now, zone).plusMonths(18).toInstant();
    final List<CalendarEvent> boundedEvents = events
        .findByFamilyIdAndDeletedAtIsNullOrderByStartDateAsc(familyId).stream()
        .filter(event -> !event.startDate().isBefore(earliest)
            && !event.startDate().isAfter(latest))
        .sorted(Comparator.comparingLong(event ->
            Math.abs(Duration.between(now, event.startDate()).toMillis())))
        .limit(MAX_EVENTS)
        .toList();

    final Map<String, Object> data = new LinkedHashMap<>();
    data.put("currentDateTime", ZonedDateTime.ofInstant(now, zone).toString());
    data.put("timeZone", zone.getId());
    data.put("parents", parents.findByFamilyIdAndStatus(familyId, CoparentAccessPolicy.ACTIVE)
        .stream().map(parent -> Map.of("id", parent.id().toHexString(),
            "name", parent.fullName())).toList());
    data.put("children", children.findByFamilyIdAndDeletedAtIsNull(familyId).stream()
        .map(child -> Map.of("id", child.id().toHexString(), "name", child.fullName())).toList());
    data.put("categories", categories.findByFamilyIdAndDeletedAtIsNullOrderByNameAsc(familyId)
        .stream().map(category -> Map.of("id", category.id().toHexString(),
            "name", category.name(), "system", category.system())).toList());
    data.put("pendingScheduleRequests", changes
        .findByFamilyIdAndDeletedAtIsNullOrderByRequestedAtDesc(familyId).stream()
        .filter(change -> "pending".equals(change.status()))
        .map(change -> Map.of("id", change.id().toHexString(),
            "requestedBy", change.requestedBy().toHexString(), "reason", change.reason(),
            "updatedAt", change.updatedAt().toString())).toList());
    data.put("conversations", conversations
        .findByFamilyIdAndDeletedAtIsNullOrderByLastMessageAtDesc(familyId).stream()
        .map(conversation -> Map.of("id", conversation.id().toHexString(),
            "type", conversation.type(), "subject", conversation.subject(),
            "parentIds", List.of(conversation.parent1Id().toHexString(),
                conversation.parent2Id().toHexString()),
            "lastMessageAt", conversation.lastMessageAt().toString(),
            "updatedAt", conversation.updatedAt().toString())).toList());
    data.put("events", boundedEvents.stream().map(AssistantContextFactory::eventMetadata).toList());
    data.put("signedInParentId", actor.id().toHexString());
    // A co-parent invited and not yet joined can share an expense, be written to and be on
    // the calendar (custody included), but cannot sign in, so they are listed apart.
    data.put("invitedCoParents", parents
        .findByFamilyIdAndStatus(familyId, CoparentAccessPolicy.INVITED).stream()
        .map(parent -> Map.of("id", parent.id().toHexString(), "name", parent.fullName()))
        .toList());
    // Unsettled expenses only, so a note about paying something back has a target to match.
    // Titles and amounts, never notes or receipt names.
    data.put("openExpenses", expenses
        .findByFamilyIdAndDeletedAtIsNullOrderByDateDescCreatedAtDesc(familyId).stream()
        .filter(expense -> !Expense.REIMBURSED.equals(expense.reimbursement().status()))
        .limit(MAX_EXPENSES)
        .map(AssistantContextFactory::expenseMetadata).toList());
    try {
      return new Context(objectMapper.writeValueAsString(data), family, now);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Unable to serialize assistant context", exception);
    }
  }

  private static Map<String, Object> expenseMetadata(final Expense expense) {
    final Map<String, Object> result = new LinkedHashMap<>();
    result.put("id", expense.id().toHexString());
    result.put("title", expense.title());
    result.put("amountPounds", "%d.%02d".formatted(expense.amountPence() / 100,
        expense.amountPence() % 100));
    result.put("timing", expense.timing());
    result.put("date", expense.date().toString());
    result.put("payerId", expense.payerId() == null ? null : expense.payerId().toHexString());
    result.put("agreement", expense.agreement().status());
    result.put("reimbursement", expense.reimbursement().status());
    result.put("updatedAt", expense.updatedAt().toString());
    return result;
  }

  private static Map<String, Object> eventMetadata(final CalendarEvent event) {
    final Map<String, Object> result = new LinkedHashMap<>();
    result.put("id", event.id().toHexString());
    result.put("type", event.type());
    result.put("title", event.title());
    result.put("startDate", event.startDate().toString());
    result.put("endDate", event.endDate() == null ? null : event.endDate().toString());
    result.put("allDay", event.allDay());
    // On a custody event, who the children are with; a rota names each turn's parent instead.
    result.put("parentId", event.parentId() == null ? null : event.parentId().toHexString());
    result.put("repeats", event.recurring() == null ? null : event.recurring().frequency());
    if (event.recurring() != null && !event.recurring().rota().isEmpty()) {
      result.put("rota", event.recurring().rota().stream()
          .map(block -> Map.of("parentId", String.valueOf(block.parentId()), "days", block.days()))
          .toList());
    }
    result.put("parentIds", event.parentIds().stream().map(ObjectId::toHexString).toList());
    result.put("childIds", event.childIds().stream().map(ObjectId::toHexString).toList());
    result.put("location", event.location());
    result.put("updatedAt", event.updatedAt().toString());
    return result;
  }

  private static ZoneId safeZone(final String value) {
    try {
      return value == null || value.isBlank() ? ZoneId.of("Europe/London") : ZoneId.of(value);
    } catch (java.time.DateTimeException exception) {
      return ZoneId.of("Europe/London");
    }
  }

  public record Context(String json, Family family, Instant generatedAt) {
  }
}
