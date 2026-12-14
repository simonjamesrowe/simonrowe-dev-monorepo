package com.simonrowe.coparent.assistant;

import com.simonrowe.coparent.assistant.AssistantInferenceService.ProposedCall;
import com.simonrowe.coparent.calendar.CustodyCalendar;
import com.simonrowe.coparent.calendar.Recurrence;
import com.simonrowe.coparent.concern.ConcernService;
import com.simonrowe.coparent.config.CoparentProperties;
import com.simonrowe.coparent.contact.FamilyContactService;
import com.simonrowe.coparent.document.DocumentService;
import com.simonrowe.coparent.expense.ExpenseService;
import com.simonrowe.coparent.model.CalendarEvent;
import com.simonrowe.coparent.model.ContactKind;
import com.simonrowe.coparent.model.DocumentSection;
import com.simonrowe.coparent.model.DueKind;
import com.simonrowe.coparent.model.EventCategory;
import com.simonrowe.coparent.model.Expense;
import com.simonrowe.coparent.model.FamilyContact;
import com.simonrowe.coparent.model.FamilyDocument;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.model.ScheduleChangeRequest;
import com.simonrowe.coparent.persistence.AssistantProposalRepository;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.ConversationRepository;
import com.simonrowe.coparent.persistence.EventCategoryRepository;
import com.simonrowe.coparent.persistence.EventRepository;
import com.simonrowe.coparent.persistence.ExpenseRepository;
import com.simonrowe.coparent.persistence.FamilyContactRepository;
import com.simonrowe.coparent.persistence.FamilyDocumentRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import com.simonrowe.coparent.persistence.ScheduleChangeRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.FamilyPermission;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Owns private proposal lifecycle operations before any approved domain execution. */
@Service
public class AssistantProposalService {

  private static final Duration RETENTION = Duration.ofDays(7);
  /**
   * Six digits in a row once spaces are ignored: the shape of a passport or NHS number, which
   * must stay in the file. Dates written with separators ({@code 2026-01-10}) never reach six.
   */
  private static final java.util.regex.Pattern IDENTIFYING_NUMBER =
      java.util.regex.Pattern.compile("[0-9]{6}");

  private static final Map<String, AssistantProposalBatch.ActionType> TOOL_TYPES = toolTypes();
  private static final Map<AssistantProposalBatch.ActionType, Set<String>> PAYLOAD_FIELDS =
      payloadFields();

  private final CoparentProperties properties;
  private final CoparentAccessPolicy access;
  private final AssistantInputValidator inputValidator;
  private final AssistantContextFactory contextFactory;
  private final AssistantInferenceService inference;
  private final AssistantProposalRepository batches;
  private final EventRepository events;
  private final EventCategoryRepository categories;
  private final ScheduleChangeRepository changes;
  private final ConversationRepository conversations;
  private final ParentRepository parents;
  private final ChildRepository children;
  private final ExpenseRepository expenses;
  private final FamilyDocumentRepository documents;
  private final AssistantDocumentLookup documentLookup;
  private final FamilyContactRepository contacts;
  private final AssistantContactLookup contactLookup;
  private final MongoTemplate mongoTemplate;
  private final Clock clock;

  /** Creates the proposal lifecycle service. */
  @Autowired
  public AssistantProposalService(
      final CoparentProperties properties,
      final CoparentAccessPolicy access,
      final AssistantInputValidator inputValidator,
      final AssistantContextFactory contextFactory,
      final AssistantInferenceService inference,
      final AssistantProposalRepository batches,
      final EventRepository events,
      final EventCategoryRepository categories,
      final ScheduleChangeRepository changes,
      final ConversationRepository conversations,
      final ParentRepository parents,
      final ChildRepository children,
      final ExpenseRepository expenses,
      final FamilyDocumentRepository documents,
      final AssistantDocumentLookup documentLookup,
      final FamilyContactRepository contacts,
      final AssistantContactLookup contactLookup,
      @Qualifier("coparentMongoTemplate") final MongoTemplate mongoTemplate) {
    this(properties, access, inputValidator, contextFactory, inference, batches, events,
        categories, changes, conversations, parents, children, expenses, documents,
        documentLookup, contacts, contactLookup, mongoTemplate, Clock.systemUTC());
  }

  AssistantProposalService(
      final CoparentProperties properties,
      final CoparentAccessPolicy access,
      final AssistantInputValidator inputValidator,
      final AssistantContextFactory contextFactory,
      final AssistantInferenceService inference,
      final AssistantProposalRepository batches,
      final EventRepository events,
      final EventCategoryRepository categories,
      final ScheduleChangeRepository changes,
      final ConversationRepository conversations,
      final ParentRepository parents,
      final ChildRepository children,
      final ExpenseRepository expenses,
      final FamilyDocumentRepository documents,
      final AssistantDocumentLookup documentLookup,
      final FamilyContactRepository contacts,
      final AssistantContactLookup contactLookup,
      final MongoTemplate mongoTemplate,
      final Clock clock) {
    this.properties = properties;
    this.access = access;
    this.inputValidator = inputValidator;
    this.contextFactory = contextFactory;
    this.inference = inference;
    this.batches = batches;
    this.events = events;
    this.categories = categories;
    this.changes = changes;
    this.conversations = conversations;
    this.parents = parents;
    this.children = children;
    this.expenses = expenses;
    this.documents = documents;
    this.documentLookup = documentLookup;
    this.contacts = contacts;
    this.contactLookup = contactLookup;
    this.mongoTemplate = mongoTemplate;
    this.clock = clock;
  }

  public boolean enabled() {
    return properties.assistant() != null && properties.assistant().enabled();
  }

  /** Analyses transient input and persists normalized proposals only. */
  public AssistantDtos.Batch analyse(
      final ObjectId familyId, final String text, final MultipartFile image) {
    requireEnabled();
    final Parent actor = access.requireParent(familyId, FamilyPermission.ASSISTANT);
    final AssistantInputValidator.ValidatedInput input = inputValidator.validate(text, image);
    final AssistantContextFactory.Context context = contextFactory.build(familyId);
    final List<ProposedCall> calls = inference.propose(context, input,
        new AssistantInferenceService.Lookups(
            arguments -> documentLookup.find(familyId, arguments),
            arguments -> contactLookup.find(familyId, arguments)));
    final List<AssistantProposalBatch.Action> actions = calls.stream()
        .filter(call -> !"no_action".equals(call.name()))
        .map(call -> normalize(familyId, actor, call)).toList();
    final Instant now = clock.instant();
    final Set<AssistantProposalBatch.InputKind> kinds = input.imageBytes() == null
        ? Set.of(AssistantProposalBatch.InputKind.TEXT)
        : input.text() == null
            ? Set.of(AssistantProposalBatch.InputKind.IMAGE)
            : Set.of(AssistantProposalBatch.InputKind.TEXT, AssistantProposalBatch.InputKind.IMAGE);
    final AssistantProposalBatch batch = batches.save(new AssistantProposalBatch(null, familyId,
        access.identity().subject(), actor.id(), actions.isEmpty()
            ? AssistantProposalBatch.BatchStatus.NO_ACTION
            : AssistantProposalBatch.BatchStatus.READY,
        properties.assistant().model(), kinds, actions, now, now, now.plus(RETENTION)));
    return AssistantDtos.Batch.from(batch);
  }

  public List<AssistantDtos.BatchSummary> list(final ObjectId familyId) {
    requireEnabled();
    access.requireParent(familyId, FamilyPermission.ASSISTANT);
    return batches.findTop20ByFamilyIdAndSubmittedBySubjectAndExpiresAtAfterOrderByCreatedAtDesc(
        familyId, access.identity().subject(), clock.instant()).stream()
        .map(AssistantDtos.BatchSummary::from).toList();
  }

  public AssistantDtos.Batch get(final ObjectId familyId, final ObjectId batchId) {
    return AssistantDtos.Batch.from(requireOwned(familyId, batchId));
  }

  /** Replaces one editable payload using an optimistic action revision. */
  public synchronized AssistantDtos.Action edit(
      final ObjectId familyId,
      final ObjectId batchId,
      final ObjectId actionId,
      final AssistantDtos.EditAction request) {
    final AssistantProposalBatch batch = requireOwned(familyId, batchId);
    final AssistantProposalBatch.Action current = findAction(batch, actionId);
    requireRevision(current, request.version());
    if (current.status() == AssistantProposalBatch.ActionStatus.APPLIED
        || current.status() == AssistantProposalBatch.ActionStatus.REJECTED
        || current.status() == AssistantProposalBatch.ActionStatus.APPLYING) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "This action can no longer be edited");
    }
    if (request.actionType() != current.actionType()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Action type cannot be changed");
    }
    final ProposedCall replacement = new ProposedCall(toolName(current.actionType()),
        request.payload() == null ? Map.of() : request.payload());
    final AssistantProposalBatch.Action normalized = normalize(familyId,
        access.requireParent(familyId, FamilyPermission.ASSISTANT), replacement);
    final AssistantProposalBatch.Action updated = new AssistantProposalBatch.Action(current.id(),
        current.actionType(), normalized.status(), normalized.payload(), normalized.fieldErrors(),
        current.revision() + 1, normalized.targetSnapshot(), null, current.operationId(), null,
        null, null);
    return AssistantDtos.Action.from(replaceAtRevision(batch, current, updated));
  }

  /** Rejects one non-terminal action without touching domain data. */
  public synchronized AssistantDtos.Action reject(
      final ObjectId familyId,
      final ObjectId batchId,
      final ObjectId actionId,
      final long version) {
    final AssistantProposalBatch batch = requireOwned(familyId, batchId);
    final AssistantProposalBatch.Action current = findAction(batch, actionId);
    requireRevision(current, version);
    if (current.status() == AssistantProposalBatch.ActionStatus.APPLIED
        || current.status() == AssistantProposalBatch.ActionStatus.REJECTED
        || current.status() == AssistantProposalBatch.ActionStatus.APPLYING) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "This action can no longer be rejected");
    }
    final AssistantProposalBatch.Action rejected = new AssistantProposalBatch.Action(current.id(),
        current.actionType(), AssistantProposalBatch.ActionStatus.REJECTED, current.payload(),
        current.fieldErrors(), current.revision() + 1, current.targetSnapshot(), null,
        current.operationId(), null, null, clock.instant());
    return AssistantDtos.Action.from(replaceAtRevision(batch, current, rejected));
  }

  AssistantProposalBatch requireOwned(final ObjectId familyId, final ObjectId batchId) {
    requireEnabled();
    access.requireParent(familyId, FamilyPermission.ASSISTANT);
    return batches.findByIdAndFamilyIdAndSubmittedBySubjectAndExpiresAtAfter(batchId, familyId,
        access.identity().subject(), clock.instant())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "Assistant batch not found"));
  }

  AssistantProposalBatch.Action findAction(
      final AssistantProposalBatch batch, final ObjectId actionId) {
    return batch.actions().stream().filter(action -> action.id().equals(actionId)).findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "Assistant action not found"));
  }

  AssistantProposalBatch.Action finalizeAction(
      final AssistantProposalBatch batch,
      final AssistantProposalBatch.Action expected,
      final AssistantProposalBatch.Action replacement) {
    final Query query = Query.query(Criteria.where("_id").is(batch.id())
        .and("familyId").is(batch.familyId())
        .and("submittedBySubject").is(access.identity().subject())
        .and("expiresAt").gt(clock.instant())
        .and("actions").elemMatch(Criteria.where("_id").is(expected.id())
            .and("revision").is(expected.revision())
            .and("status").is(expected.status())));
    final AssistantProposalBatch saved = mongoTemplate.findAndModify(query,
        new Update().set("actions.$", replacement).set("updatedAt", clock.instant()),
        FindAndModifyOptions.options().returnNew(true), AssistantProposalBatch.class);
    if (saved == null) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "The action was changed in another request");
    }
    return findAction(saved, replacement.id());
  }

  private AssistantProposalBatch.Action replaceAtRevision(
      final AssistantProposalBatch batch,
      final AssistantProposalBatch.Action current,
      final AssistantProposalBatch.Action replacement) {
    final Query query = Query.query(Criteria.where("_id").is(batch.id())
        .and("familyId").is(batch.familyId())
        .and("submittedBySubject").is(access.identity().subject())
        .and("expiresAt").gt(clock.instant())
        .and("actions").elemMatch(Criteria.where("_id").is(current.id())
            .and("revision").is(current.revision())
            .and("status").is(current.status())));
    final AssistantProposalBatch saved = mongoTemplate.findAndModify(query,
        new Update().set("actions.$", replacement).set("updatedAt", clock.instant()),
        FindAndModifyOptions.options().returnNew(true), AssistantProposalBatch.class);
    if (saved == null) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "The action was changed in another request");
    }
    return findAction(saved, replacement.id());
  }

  /** Claims a pending or failed action with a database-level revision comparison. */
  AssistantProposalBatch claim(
      final ObjectId familyId,
      final ObjectId batchId,
      final ObjectId actionId,
      final long version) {
    requireEnabled();
    access.requireParent(familyId, FamilyPermission.ASSISTANT);
    final Criteria action = Criteria.where("_id").is(actionId)
        .and("revision").is(version)
        .and("status").in(AssistantProposalBatch.ActionStatus.PENDING,
            AssistantProposalBatch.ActionStatus.FAILED);
    final Query query = Query.query(Criteria.where("_id").is(batchId)
        .and("familyId").is(familyId)
        .and("submittedBySubject").is(access.identity().subject())
        .and("expiresAt").gt(clock.instant())
        .and("actions").elemMatch(action));
    final Update update = new Update()
        .set("actions.$.status", AssistantProposalBatch.ActionStatus.APPLYING)
        .set("actions.$.claimedAt", clock.instant())
        .unset("actions.$.failureMessage")
        .inc("actions.$.revision", 1)
        .set("updatedAt", clock.instant());
    return mongoTemplate.findAndModify(query, update,
        FindAndModifyOptions.options().returnNew(true), AssistantProposalBatch.class);
  }

  /** Reclaims only an abandoned applying action so one recovery request owns reconciliation. */
  AssistantProposalBatch reclaim(
      final ObjectId familyId,
      final ObjectId batchId,
      final ObjectId actionId,
      final long currentRevision,
      final Instant staleBefore) {
    requireEnabled();
    access.requireParent(familyId, FamilyPermission.ASSISTANT);
    final Criteria action = Criteria.where("_id").is(actionId)
        .and("revision").is(currentRevision)
        .and("status").is(AssistantProposalBatch.ActionStatus.APPLYING)
        .and("claimedAt").lte(staleBefore);
    final Query query = Query.query(Criteria.where("_id").is(batchId)
        .and("familyId").is(familyId)
        .and("submittedBySubject").is(access.identity().subject())
        .and("expiresAt").gt(clock.instant())
        .and("actions").elemMatch(action));
    final Update update = new Update()
        .set("actions.$.claimedAt", clock.instant())
        .inc("actions.$.revision", 1)
        .set("updatedAt", clock.instant());
    return mongoTemplate.findAndModify(query, update,
        FindAndModifyOptions.options().returnNew(true), AssistantProposalBatch.class);
  }

  private AssistantProposalBatch.Action normalize(
      final ObjectId familyId, final Parent actor, final ProposedCall call) {
    final AssistantProposalBatch.ActionType type = TOOL_TYPES.get(call.name());
    if (type == null) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
          "The assistant returned an unknown action type");
    }
    final Map<String, Object> payload = new LinkedHashMap<>(call.arguments());
    if (!PAYLOAD_FIELDS.get(type).containsAll(payload.keySet())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "The action contains unsupported fields");
    }
    final List<AssistantProposalBatch.FieldError> errors = new ArrayList<>();
    AssistantProposalBatch.TargetSnapshot target = null;
    switch (type) {
      case CREATE_EVENT -> {
        validateEventReferences(familyId, payload, errors);
        validateEventValues(payload, true, errors);
      }
      case UPDATE_EVENT -> {
        validateEventUpdateReferences(familyId, payload, errors);
        validateEventValues(payload, false, errors);
        target = eventTarget(familyId, payload, errors);
      }
      case DELETE_EVENT -> target = eventTarget(familyId, payload, errors);
      case CREATE_CATEGORY -> requireText(payload, "name", errors);
      case UPDATE_CATEGORY, DELETE_CATEGORY -> target = categoryTarget(familyId, payload, errors);
      case CREATE_SCHEDULE_CHANGE -> {
        requireText(payload, "type", errors);
        requireText(payload, "newStartDate", errors);
        requireText(payload, "newEndDate", errors);
        requireText(payload, "reason", errors);
        validateScheduleValues(payload, errors);
        optionalFamilyId(payload, "originalEventId", events
            .findByFamilyIdAndDeletedAtIsNullOrderByStartDateAsc(familyId).stream()
            .map(CalendarEvent::id).collect(java.util.stream.Collectors.toSet()), errors);
      }
      case WITHDRAW_SCHEDULE_CHANGE -> target = changeTarget(familyId, actor, payload, errors);
      case START_MESSAGE_CONVERSATION -> {
        requireText(payload, "message", errors);
        optionalFamilyId(payload, "recipientId", messageRecipients(familyId, actor), errors);
      }
      case SEND_MESSAGE -> {
        requireText(payload, "message", errors);
        target = conversationTarget(familyId, payload, errors);
      }
      case CREATE_PERMISSION_REQUEST -> {
        requireText(payload, "type", errors);
        requireText(payload, "description", errors);
        if (text(payload.get("type")) != null && !Set.of(
            "medical", "travel", "schedule", "extracurricular")
            .contains(text(payload.get("type")))) {
          errors.add(new AssistantProposalBatch.FieldError("type",
              "Choose a supported permission request type"));
        }
        requiredFamilyId(payload, "childId",
            children.findByFamilyIdAndDeletedAtIsNull(familyId).stream()
                .map(child -> child.id()).collect(java.util.stream.Collectors.toSet()), errors);
      }
      case CREATE_EXPENSE -> validateExpense(familyId, payload, errors);
      case MARK_EXPENSE_PAID -> {
        target = expenseTarget(familyId, payload, errors,
            expense -> Expense.UPCOMING.equals(expense.timing()),
            "Select an upcoming expense from this family");
        requiredFamilyId(payload, "payerId", expenseParents(familyId), errors);
        parsedDate(payload, "paidOn", errors);
        requireText(payload, "paidOn", errors);
        if (text(payload.get("amount")) != null) {
          poundsSterling(payload, errors);
        }
      }
      case CLAIM_EXPENSE_REIMBURSEMENT -> target = expenseTarget(familyId, payload, errors,
          expense -> Expense.AGREED.equals(expense.agreement().status())
              && Expense.OUTSTANDING.equals(expense.reimbursement().status())
              && expense.payerId() != null && !actor.id().equals(expense.payerId()),
          "Select an expense you still owe on");
      case CREATE_DOCUMENT -> validateDocument(familyId, payload, errors);
      case ADD_DOCUMENT_VERSION -> {
        target = documentTarget(familyId, payload, errors);
        validateDocumentDates(payload, errors);
      }
      case CREATE_CUSTODY_ROTA -> validateRota(familyId, payload, errors);
      case CREATE_CONTACT -> validateContact(familyId, payload, false, errors);
      case CREATE_CONCERN -> validateConcern(familyId, payload, errors);
      case UPDATE_CONTACT -> {
        target = contactTarget(familyId, payload, errors);
        validateContact(familyId, payload, true, errors);
      }
    }
    final AssistantProposalBatch.ActionStatus status = errors.isEmpty()
        ? AssistantProposalBatch.ActionStatus.PENDING
        : AssistantProposalBatch.ActionStatus.BLOCKED;
    return new AssistantProposalBatch.Action(new ObjectId(), type, status, payload, errors, 0,
        target, null, new ObjectId(), null, null, null);
  }

  /**
   * Checks a proposed expense the way the form would. Two things are deliberately never
   * guessed: a missing child is a field error, and an amount in any currency other than pounds
   * is a field error rather than a conversion.
   */
  private void validateExpense(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    requireText(payload, "title", errors);
    poundsSterling(payload, errors);
    final String category = text(payload.get("category"));
    if (category == null || !ExpenseService.CATEGORIES.contains(category)) {
      errors.add(new AssistantProposalBatch.FieldError("category", "Choose a category"));
    }
    requiredFamilyIds(payload, "childIds", children.findByFamilyIdAndDeletedAtIsNull(familyId)
        .stream().map(child -> child.id()).collect(java.util.stream.Collectors.toSet()), errors);
    final String timing = text(payload.get("timing"));
    if (!Expense.PAID.equals(timing) && !Expense.UPCOMING.equals(timing)) {
      errors.add(new AssistantProposalBatch.FieldError("timing",
          "Say whether it has been paid or is coming up"));
    }
    requireText(payload, "date", errors);
    parsedDate(payload, "date", errors);
    if (Expense.PAID.equals(timing) && text(payload.get("payerId")) == null) {
      errors.add(new AssistantProposalBatch.FieldError("payerId", "Say who paid"));
    } else {
      optionalFamilyId(payload, "payerId", expenseParents(familyId), errors);
    }
    Object share = payload.get("sharePercent");
    // The review card's editor sends numbers back as text.
    if (share instanceof String typed && typed.trim().matches("\\d{1,3}")) {
      share = Integer.parseInt(typed.trim());
    } else if (share instanceof String typed && typed.isBlank()) {
      share = null;
    }
    if (share == null) {
      payload.put("sharePercent", 50);
    } else if (!(share instanceof Number number) || number.doubleValue() != number.intValue()
        || number.intValue() < 0 || number.intValue() > 100) {
      errors.add(new AssistantProposalBatch.FieldError("sharePercent",
          "Use a whole percentage from 0 to 100"));
    } else {
      payload.put("sharePercent", number.intValue());
    }
  }

  /**
   * Checks a proposed document the way the add form would, and refuses any field that carries
   * what looks like an identifying number: the model is told never to copy one, and this is
   * what holds if it does.
   */
  private void validateDocument(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    requireText(payload, "title", errors);
    final String title = text(payload.get("title"));
    if (title != null && title.length() > DocumentService.MAX_TITLE) {
      errors.add(new AssistantProposalBatch.FieldError("title",
          "Use up to %d characters".formatted(DocumentService.MAX_TITLE)));
    }
    final String section = text(payload.get("section"));
    final DocumentSection parsed = enumValue(DocumentSection.class, section);
    if (parsed == null) {
      errors.add(new AssistantProposalBatch.FieldError("section", "Choose a section"));
    } else {
      payload.put("section", parsed.name());
    }
    if (payload.get("childIds") == null) {
      payload.put("childIds", List.of());
    }
    optionalFamilyIds(payload, "childIds", children.findByFamilyIdAndDeletedAtIsNull(familyId)
        .stream().map(child -> child.id()).collect(java.util.stream.Collectors.toSet()), errors);
    final String note = text(payload.get("note"));
    if (note != null && note.length() > DocumentService.MAX_NOTE) {
      errors.add(new AssistantProposalBatch.FieldError("note",
          "Use up to %d characters".formatted(DocumentService.MAX_NOTE)));
    }
    for (final String field : List.of("title", "note")) {
      final String value = text(payload.get(field));
      if (value != null && IDENTIFYING_NUMBER.matcher(value.replace(" ", "")).find()) {
        errors.add(new AssistantProposalBatch.FieldError(field,
            "Leave identifying numbers out; they stay in the file"));
      }
    }
    validateDocumentDates(payload, errors);
  }

  /** The issue date is required; an expiry or review date needs both the date and its kind. */
  private static void validateDocumentDates(
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    requireText(payload, "datedOn", errors);
    parsedDate(payload, "datedOn", errors);
    parsedDate(payload, "dueOn", errors);
    final String kindText = text(payload.get("dueKind"));
    final DueKind kind = enumValue(DueKind.class, kindText);
    if (kindText != null && kind == null) {
      errors.add(new AssistantProposalBatch.FieldError("dueKind",
          "Choose whether it expires or is reviewed"));
    } else if (kind != null) {
      payload.put("dueKind", kind.name());
    }
    final boolean hasDue = text(payload.get("dueOn")) != null;
    if (hasDue && kindText == null) {
      errors.add(new AssistantProposalBatch.FieldError("dueKind",
          "Say whether the date is an expiry or a review"));
    } else if (!hasDue && kindText != null) {
      errors.add(new AssistantProposalBatch.FieldError("dueOn",
          "Give the expiry or review date, or clear what kind it is"));
    }
  }

  /**
   * Checks a proposed concern the way the concerns log would, so a card the parent approves is
   * not then refused. "Who had them?" is filled from the custody calendar when the source did not
   * say, as the page does, and left for the parent to choose when the calendar does not say
   * either.
   */
  private void validateConcern(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    requireText(payload, "occurredOn", errors);
    final java.time.LocalDate occurredOn = parsedDate(payload, "occurredOn", errors);
    final java.time.LocalDate today = java.time.LocalDate.now(
        clock.withZone(java.time.ZoneId.of("Europe/London")));
    if (occurredOn != null && (occurredOn.isBefore(ConcernService.EARLIEST)
        || occurredOn.isAfter(today.plusDays(1)))) {
      errors.add(new AssistantProposalBatch.FieldError("occurredOn",
          "That date is in the future, or too long ago"));
    }
    final String time = text(payload.get("occurredTime"));
    if (time != null && !time.matches("([01]\\d|2[0-3]):[0-5]\\d")) {
      errors.add(new AssistantProposalBatch.FieldError("occurredTime",
          "Give the time as hours and minutes, like 16:00"));
    }
    // "About this time" means nothing without a time, and a missing flag means exact.
    if (time == null || !(payload.get("timeApproximate") instanceof Boolean)) {
      payload.put("timeApproximate", false);
    }
    requiredFamilyIds(payload, "childIds", children.findByFamilyIdAndDeletedAtIsNull(familyId)
        .stream().map(child -> child.id()).collect(java.util.stream.Collectors.toSet()), errors);
    final String category = text(payload.get("category"));
    if (category != null && !ConcernService.CATEGORIES.contains(category)) {
      payload.put("category", null);
    }
    final String source = text(payload.get("source"));
    if (source != null && !ConcernService.SOURCES.contains(source)) {
      payload.put("source", null);
    }
    final Set<ObjectId> custodyParents = parents.findByFamilyIdAndStatusIn(familyId,
            List.of(CoparentAccessPolicy.ACTIVE, CoparentAccessPolicy.INVITED,
                CoparentAccessPolicy.UNINVITED)).stream()
        .map(Parent::id).collect(java.util.stream.Collectors.toSet());
    if (text(payload.get("custodyParentId")) == null && occurredOn != null) {
      CustodyCalendar.parentOn(occurredOn,
              events.findByFamilyIdAndDeletedAtIsNullOrderByStartDateAsc(familyId))
          .filter(custodyParents::contains)
          .ifPresent(parentId -> payload.put("custodyParentId", parentId.toHexString()));
    }
    optionalFamilyId(payload, "custodyParentId", custodyParents, errors);
    requireText(payload, "title", errors);
    maxLength(payload, "title", ConcernService.MAX_TITLE, errors);
    requireText(payload, "whatHappened", errors);
    maxLength(payload, "whatHappened", ConcernService.MAX_WHAT_HAPPENED, errors);
    maxLength(payload, "childWords", ConcernService.MAX_CHILD_WORDS, errors);
    maxLength(payload, "actionTaken", ConcernService.MAX_ACTION_TAKEN, errors);
  }

  /**
   * Checks a proposed contact the way the Contacts form would. A phone, email or website the
   * form would refuse is a field error rather than a guess, and a website is stored in the form's
   * shape ({@code club.example} becomes {@code https://club.example}). On an update every field
   * is optional, but at least one must say what changes.
   */
  private void validateContact(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final boolean update,
      final List<AssistantProposalBatch.FieldError> errors) {
    if (!update) {
      requireText(payload, "name", errors);
    }
    maxLength(payload, "name", FamilyContactService.MAX_NAME, errors);
    maxLength(payload, "organisation", FamilyContactService.MAX_ORGANISATION, errors);
    maxLength(payload, "role", FamilyContactService.MAX_ROLE, errors);
    maxLength(payload, "address", FamilyContactService.MAX_ADDRESS, errors);
    maxLength(payload, "note", FamilyContactService.MAX_NOTE, errors);
    final String kindText = text(payload.get("kind"));
    final ContactKind kind = enumValue(ContactKind.class, kindText);
    if (kind != null) {
      payload.put("kind", kind.name());
    } else if (!update || kindText != null) {
      errors.add(new AssistantProposalBatch.FieldError("kind", "Choose what kind of contact"));
    }
    if (payload.get("childIds") == null) {
      payload.put("childIds", List.of());
    }
    optionalFamilyIds(payload, "childIds", children.findByFamilyIdAndDeletedAtIsNull(familyId)
        .stream().map(child -> child.id()).collect(java.util.stream.Collectors.toSet()), errors);
    contactDetail(payload, "phone", FamilyContactService::phone, errors);
    contactDetail(payload, "email", FamilyContactService::email, errors);
    contactDetail(payload, "website", FamilyContactService::website, errors);
    final boolean reachable = java.util.stream.Stream.of("phone", "email", "address", "website")
        .anyMatch(field -> text(payload.get(field)) != null);
    if (!update && !reachable) {
      errors.add(new AssistantProposalBatch.FieldError("phone",
          "Add a phone number, email, address or website"));
    }
    if (update && !reachable && stringList(payload.get("childIds")).isEmpty()
        && java.util.stream.Stream.of("kind", "name", "organisation", "role", "note")
            .allMatch(field -> text(payload.get(field)) == null)) {
      errors.add(new AssistantProposalBatch.FieldError("name",
          "Say what to change about this contact"));
    }
  }

  /** Runs the Contacts form's own check on one detail, keeping its cleaned value. */
  private static void contactDetail(
      final Map<String, Object> payload,
      final String field,
      final java.util.function.UnaryOperator<String> check,
      final List<AssistantProposalBatch.FieldError> errors) {
    final String value = text(payload.get(field));
    if (value == null) {
      return;
    }
    try {
      payload.put(field, check.apply(value));
    } catch (ResponseStatusException refused) {
      errors.add(new AssistantProposalBatch.FieldError(field, refused.getReason()));
    }
  }

  private static void maxLength(
      final Map<String, Object> payload,
      final String field,
      final int max,
      final List<AssistantProposalBatch.FieldError> errors) {
    final String value = text(payload.get(field));
    if (value != null && value.length() > max) {
      errors.add(new AssistantProposalBatch.FieldError(field,
          "Use up to %d characters".formatted(max)));
    }
  }

  private AssistantProposalBatch.TargetSnapshot contactTarget(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    final ObjectId id = exactTarget(payload, "contactId", errors);
    if (id == null) {
      return hintTarget("contact", payload);
    }
    final FamilyContact contact = contacts.findByIdAndFamilyId(id, familyId)
        .filter(found -> found.archivedAt() == null).orElse(null);
    if (contact == null) {
      payload.put("contactId", null);
      errors.add(new AssistantProposalBatch.FieldError("contactId",
          "Select a contact from this family"));
      return hintTarget("contact", payload);
    }
    return new AssistantProposalBatch.TargetSnapshot(
        "contact", id, contact.updatedAt(), null);
  }

  private AssistantProposalBatch.TargetSnapshot documentTarget(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    final ObjectId id = exactTarget(payload, "documentId", errors);
    if (id == null) {
      return hintTarget("document", payload);
    }
    final FamilyDocument document = documents.findByIdAndFamilyId(id, familyId)
        .filter(found -> found.archivedAt() == null).orElse(null);
    if (document == null) {
      payload.put("documentId", null);
      errors.add(new AssistantProposalBatch.FieldError("documentId",
          "Select a document from this family"));
      return hintTarget("document", payload);
    }
    return new AssistantProposalBatch.TargetSnapshot(
        "document", id, document.updatedAt(), null);
  }

  private static <E extends Enum<E>> E enumValue(final Class<E> type, final String value) {
    if (value == null) {
      return null;
    }
    try {
      return Enum.valueOf(type, value.strip().toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException unknown) {
      return null;
    }
  }

  /** The amount is pounds with up to two decimals, and nothing but pounds. */
  private static void poundsSterling(
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    // The note's own currency is kept until the parent chooses GBP, so saving the card again
    // without looking cannot turn $40 into £40.
    final String currency = text(payload.get("currency"));
    if (currency == null) {
      errors.add(new AssistantProposalBatch.FieldError("currency",
          "Choose pounds sterling (GBP)"));
    } else if (!Expense.GBP.equalsIgnoreCase(currency)) {
      errors.add(new AssistantProposalBatch.FieldError("currency",
          "Expenses are in pounds sterling. The note gave %s: check the amount, then choose GBP."
              .formatted(currency)));
    } else {
      payload.put("currency", Expense.GBP);
    }
    final Long pence = pence(text(payload.get("amount")));
    if (pence == null || pence < 1 || pence > ExpenseService.MAX_AMOUNT_PENCE) {
      errors.add(new AssistantProposalBatch.FieldError("amount",
          "Enter an amount in pounds, such as 45.00"));
    } else {
      payload.put("amount", "%d.%02d".formatted(pence / 100, pence % 100));
    }
  }

  /** Parses pounds such as {@code 45}, {@code 45.5} or {@code 45.50} into pence. */
  public static Long pence(final String pounds) {
    if (pounds == null) {
      return null;
    }
    final String value = pounds.trim().replaceFirst("^£", "").replace(",", "");
    // Anchored and bounded: no quantifier a crafted string could make backtrack.
    if (!value.matches("\\d{1,6}(\\.\\d{1,2})?")) {
      return null;
    }
    final int dot = value.indexOf('.');
    if (dot < 0) {
      return Long.parseLong(value) * 100;
    }
    final String fraction = (value.substring(dot + 1) + "0").substring(0, 2);
    return Long.parseLong(value.substring(0, dot)) * 100 + Long.parseLong(fraction);
  }

  /** Who can pay a shared expense: the family's parents, and a co-parent invited to join. */
  private Set<ObjectId> expenseParents(final ObjectId familyId) {
    return parents.findByFamilyIdAndStatusIn(familyId,
            List.of(CoparentAccessPolicy.ACTIVE, CoparentAccessPolicy.INVITED)).stream()
        .map(Parent::id).collect(java.util.stream.Collectors.toSet());
  }

  /**
   * Who an event, a custody block or a rota turn can name: the family's parents and a
   * co-parent invited to join, exactly as {@code CalendarService} accepts them.
   */
  private Set<ObjectId> calendarParents(final ObjectId familyId) {
    return parents.findByFamilyIdAndStatusIn(familyId,
            List.of(CoparentAccessPolicy.ACTIVE, CoparentAccessPolicy.INVITED)).stream()
        .map(Parent::id).collect(java.util.stream.Collectors.toSet());
  }

  /**
   * Who a new thread can go to: the other active parents, or the invited co-parent while
   * nobody else has joined, exactly as {@code MessagingService} decides it.
   */
  private Set<ObjectId> messageRecipients(final ObjectId familyId, final Parent actor) {
    final Set<ObjectId> active = othersWithStatus(familyId, actor, CoparentAccessPolicy.ACTIVE);
    return active.isEmpty()
        ? othersWithStatus(familyId, actor, CoparentAccessPolicy.INVITED) : active;
  }

  private Set<ObjectId> othersWithStatus(
      final ObjectId familyId,
      final Parent actor,
      final String status) {
    return parents.findByFamilyIdAndStatus(familyId, status).stream()
        .map(Parent::id).filter(id -> !id.equals(actor.id()))
        .collect(java.util.stream.Collectors.toSet());
  }

  private Set<ObjectId> familyParents(final ObjectId familyId) {
    return parents.findByFamilyIdAndStatus(familyId, CoparentAccessPolicy.ACTIVE).stream()
        .map(Parent::id).collect(java.util.stream.Collectors.toSet());
  }

  private AssistantProposalBatch.TargetSnapshot expenseTarget(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors,
      final java.util.function.Predicate<Expense> eligible,
      final String message) {
    final ObjectId id = exactTarget(payload, "expenseId", errors);
    if (id == null) {
      return hintTarget("expense", payload);
    }
    final Expense expense = expenses.findByIdAndFamilyIdAndDeletedAtIsNull(id, familyId)
        .orElse(null);
    if (expense == null || !eligible.test(expense)) {
      payload.put("expenseId", null);
      errors.add(new AssistantProposalBatch.FieldError("expenseId", message));
      return hintTarget("expense", payload);
    }
    return new AssistantProposalBatch.TargetSnapshot("expense", id, expense.updatedAt(), null);
  }

  private void validateEventReferences(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    requireText(payload, "title", errors);
    requireText(payload, "startDate", errors);
    final Set<ObjectId> allowedChildren = children.findByFamilyIdAndDeletedAtIsNull(familyId)
        .stream().map(child -> child.id()).collect(java.util.stream.Collectors.toSet());
    requiredFamilyIds(payload, "childIds", allowedChildren, errors);
    final Set<ObjectId> allowedParents = calendarParents(familyId);
    optionalFamilyId(payload, "parentId", allowedParents, errors);
    optionalFamilyIds(payload, "parentIds", allowedParents, errors);
  }

  /**
   * Checks a proposed custody rota. The blocks are kept in the order the note gave them, since
   * the order is the rota; a block whose parent cannot be matched has its parent cleared so the
   * parent picks it. A rota for nobody in particular is for every child.
   */
  private void validateRota(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    requireText(payload, "startDate", errors);
    final Instant start = parsedInstant(payload, "startDate", errors);
    final Instant end = parsedInstant(payload, "endDate", errors);
    if (start != null && end != null && end.isBefore(start)) {
      errors.add(new AssistantProposalBatch.FieldError("endDate",
          "The rota cannot end before it starts"));
    }
    final Set<String> allowedParents = calendarParents(familyId).stream()
        .map(ObjectId::toHexString).collect(java.util.stream.Collectors.toSet());
    final List<Map<String, Object>> blocks = new ArrayList<>();
    boolean unmatched = false;
    boolean badDays = false;
    int total = 0;
    if (payload.get("blocks") instanceof List<?> supplied) {
      for (final Object item : supplied) {
        if (!(item instanceof Map<?, ?> block)) {
          continue;
        }
        final String parentId = text(block.get("parentId"));
        final boolean known = parentId != null && allowedParents.contains(parentId);
        unmatched |= !known;
        final Integer days = block.get("days") instanceof Number number
            && number.doubleValue() == Math.rint(number.doubleValue())
            ? number.intValue() : null;
        badDays |= days == null || days < 1;
        total += days == null ? 0 : Math.max(days, 0);
        final Map<String, Object> kept = new LinkedHashMap<>();
        kept.put("parentId", known ? parentId : null);
        kept.put("days", days);
        blocks.add(kept);
      }
    }
    payload.put("blocks", List.copyOf(blocks));
    if (blocks.isEmpty() || blocks.size() > Recurrence.MAX_ROTA_BLOCKS) {
      errors.add(new AssistantProposalBatch.FieldError("blocks",
          "Give the rota between 1 and %d turns".formatted(Recurrence.MAX_ROTA_BLOCKS)));
    } else if (unmatched) {
      errors.add(new AssistantProposalBatch.FieldError("blocks",
          "Choose which parent has the children in each turn"));
    } else if (badDays || total > Recurrence.MAX_ROTA_DAYS) {
      errors.add(new AssistantProposalBatch.FieldError("blocks",
          "Each turn needs at least one day, and the whole rota at most %d"
              .formatted(Recurrence.MAX_ROTA_DAYS)));
    }
    final List<String> liveChildren = children.findByFamilyIdAndDeletedAtIsNull(familyId).stream()
        .map(child -> child.id().toHexString()).toList();
    if (stringList(payload.get("childIds")).isEmpty()) {
      payload.put("childIds", liveChildren);
    }
    requiredFamilyIds(payload, "childIds", liveChildren.stream().map(ObjectId::new)
        .collect(java.util.stream.Collectors.toSet()), errors);
  }

  private void validateEventUpdateReferences(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    final Set<ObjectId> allowedChildren = children.findByFamilyIdAndDeletedAtIsNull(familyId)
        .stream().map(child -> child.id()).collect(java.util.stream.Collectors.toSet());
    if (payload.get("childIds") instanceof List<?> suppliedChildren
        && suppliedChildren.isEmpty()) {
      errors.add(new AssistantProposalBatch.FieldError("childIds",
          "Select at least one child"));
    } else {
      optionalFamilyIds(payload, "childIds", allowedChildren, errors);
    }
    final Set<ObjectId> allowedParents = calendarParents(familyId);
    optionalFamilyId(payload, "parentId", allowedParents, errors);
    optionalFamilyIds(payload, "parentIds", allowedParents, errors);
  }

  private static void validateEventValues(
      final Map<String, Object> payload,
      final boolean create,
      final List<AssistantProposalBatch.FieldError> errors) {
    if (create) {
      requireText(payload, "type", errors);
    }
    final Instant start = parsedInstant(payload, "startDate", errors);
    final Instant end = parsedInstant(payload, "endDate", errors);
    if (start != null && end != null && end.isBefore(start)) {
      errors.add(new AssistantProposalBatch.FieldError("endDate",
          "Event end cannot precede its start"));
    }
    final String frequency = text(payload.get("recurringFrequency"));
    if (frequency != null) {
      Recurrence.canonicalFrequency(frequency).ifPresentOrElse(
          canonical -> payload.put("recurringFrequency", canonical),
          () -> errors.add(new AssistantProposalBatch.FieldError("recurringFrequency",
              "Choose daily or weekly recurrence")));
    }
    if (payload.get("recurringDays") instanceof List<?> days) {
      final List<String> canonical = new ArrayList<>();
      for (final Object day : days) {
        final String name = Recurrence.canonicalDay(day instanceof String value ? value : null)
            .orElse(null);
        if (name == null) {
          errors.add(new AssistantProposalBatch.FieldError("recurringDays",
              "Use weekday names such as monday"));
          return;
        }
        if (!canonical.contains(name)) {
          canonical.add(name);
        }
      }
      payload.put("recurringDays", List.copyOf(canonical));
    }
  }

  private static Instant parsedInstant(
      final Map<String, Object> payload,
      final String field,
      final List<AssistantProposalBatch.FieldError> errors) {
    final String value = text(payload.get(field));
    if (value == null) {
      return null;
    }
    try {
      return Instant.parse(value);
    } catch (java.time.format.DateTimeParseException exception) {
      try {
        return java.time.LocalDate.parse(value)
            .atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
      } catch (java.time.format.DateTimeParseException dateException) {
        errors.add(new AssistantProposalBatch.FieldError(field,
            "Use YYYY-MM-DD or a complete ISO-8601 date and time"));
        return null;
      }
    }
  }

  private static void validateScheduleValues(
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    final String type = text(payload.get("type"));
    if (type != null && !Set.of("swap", "extend", "add", "remove").contains(type)) {
      errors.add(new AssistantProposalBatch.FieldError("type",
          "Choose swap, extend, add, or remove"));
    }
    final java.time.LocalDate start = parsedDate(payload, "newStartDate", errors);
    final java.time.LocalDate end = parsedDate(payload, "newEndDate", errors);
    if (start != null && end != null && end.isBefore(start)) {
      errors.add(new AssistantProposalBatch.FieldError("newEndDate",
          "The proposed end cannot precede its start"));
    }
  }

  private static java.time.LocalDate parsedDate(
      final Map<String, Object> payload,
      final String field,
      final List<AssistantProposalBatch.FieldError> errors) {
    final String value = text(payload.get(field));
    if (value == null) {
      return null;
    }
    try {
      return java.time.LocalDate.parse(value);
    } catch (java.time.format.DateTimeParseException exception) {
      errors.add(new AssistantProposalBatch.FieldError(field, "Use YYYY-MM-DD"));
      return null;
    }
  }

  private AssistantProposalBatch.TargetSnapshot eventTarget(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    final ObjectId id = exactTarget(payload, "eventId", errors);
    if (id == null) {
      return hintTarget("event", payload);
    }
    final CalendarEvent event = events.findByIdAndFamilyIdAndDeletedAtIsNull(id, familyId)
        .orElse(null);
    if (event == null) {
      payload.put("eventId", null);
      errors.add(new AssistantProposalBatch.FieldError("eventId",
          "Select an event from this family"));
      return hintTarget("event", payload);
    }
    return new AssistantProposalBatch.TargetSnapshot("event", id, event.updatedAt(), null);
  }

  private AssistantProposalBatch.TargetSnapshot categoryTarget(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    final ObjectId id = exactTarget(payload, "categoryId", errors);
    if (id == null) {
      return hintTarget("event_category", payload);
    }
    final EventCategory category = categories
        .findByIdAndFamilyIdAndDeletedAtIsNull(id, familyId).orElse(null);
    if (category == null || category.system()) {
      payload.put("categoryId", null);
      errors.add(new AssistantProposalBatch.FieldError("categoryId",
          "Select a non-system category from this family"));
      return hintTarget("event_category", payload);
    }
    return new AssistantProposalBatch.TargetSnapshot(
        "event_category", id, category.updatedAt(), null);
  }

  private AssistantProposalBatch.TargetSnapshot changeTarget(
      final ObjectId familyId,
      final Parent actor,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    final ObjectId id = exactTarget(payload, "requestId", errors);
    if (id == null) {
      return hintTarget("schedule_change_request", payload);
    }
    final ScheduleChangeRequest change = changes
        .findByIdAndFamilyIdAndDeletedAtIsNull(id, familyId).orElse(null);
    if (change == null || !actor.id().equals(change.requestedBy())
        || !"pending".equals(change.status())) {
      payload.put("requestId", null);
      errors.add(new AssistantProposalBatch.FieldError("requestId",
          "Select one of your pending schedule requests"));
      return hintTarget("schedule_change_request", payload);
    }
    return new AssistantProposalBatch.TargetSnapshot(
        "schedule_change_request", id, change.updatedAt(), null);
  }

  private AssistantProposalBatch.TargetSnapshot conversationTarget(
      final ObjectId familyId,
      final Map<String, Object> payload,
      final List<AssistantProposalBatch.FieldError> errors) {
    final ObjectId id = exactTarget(payload, "conversationId", errors);
    if (id == null) {
      return hintTarget("conversation", payload);
    }
    final var conversation = conversations
        .findByIdAndFamilyIdAndDeletedAtIsNull(id, familyId).orElse(null);
    if (conversation == null) {
      payload.put("conversationId", null);
      errors.add(new AssistantProposalBatch.FieldError("conversationId",
          "Select a conversation from this family"));
      return hintTarget("conversation", payload);
    }
    return new AssistantProposalBatch.TargetSnapshot(
        "conversation", id, conversation.updatedAt(), null);
  }

  private static AssistantProposalBatch.TargetSnapshot hintTarget(
      final String type, final Map<String, Object> payload) {
    return new AssistantProposalBatch.TargetSnapshot(type, null, null,
        text(payload.get("targetHint")));
  }

  private static ObjectId exactTarget(
      final Map<String, Object> payload,
      final String field,
      final List<AssistantProposalBatch.FieldError> errors) {
    final String value = text(payload.get(field));
    if (value == null || !ObjectId.isValid(value)) {
      payload.put(field, null);
      errors.add(new AssistantProposalBatch.FieldError(field, "Select an exact target"));
      return null;
    }
    return new ObjectId(value);
  }

  private static void requireText(
      final Map<String, Object> payload,
      final String field,
      final List<AssistantProposalBatch.FieldError> errors) {
    if (text(payload.get(field)) == null) {
      errors.add(new AssistantProposalBatch.FieldError(field, "This field is required"));
    }
  }

  private static void requiredFamilyId(
      final Map<String, Object> payload,
      final String field,
      final Set<ObjectId> allowed,
      final List<AssistantProposalBatch.FieldError> errors) {
    final String value = text(payload.get(field));
    if (value == null || !ObjectId.isValid(value) || !allowed.contains(new ObjectId(value))) {
      payload.put(field, null);
      errors.add(new AssistantProposalBatch.FieldError(field,
          "Select a record from this family"));
    }
  }

  private static void optionalFamilyId(
      final Map<String, Object> payload,
      final String field,
      final Set<ObjectId> allowed,
      final List<AssistantProposalBatch.FieldError> errors) {
    if (text(payload.get(field)) != null) {
      requiredFamilyId(payload, field, allowed, errors);
    }
  }

  private static void requiredFamilyIds(
      final Map<String, Object> payload,
      final String field,
      final Set<ObjectId> allowed,
      final List<AssistantProposalBatch.FieldError> errors) {
    final List<String> values = stringList(payload.get(field));
    if (values.isEmpty() || values.stream().anyMatch(value -> !ObjectId.isValid(value)
        || !allowed.contains(new ObjectId(value)))) {
      payload.put(field, List.of());
      errors.add(new AssistantProposalBatch.FieldError(field,
          "Select at least one record from this family"));
    }
  }

  private static void optionalFamilyIds(
      final Map<String, Object> payload,
      final String field,
      final Set<ObjectId> allowed,
      final List<AssistantProposalBatch.FieldError> errors) {
    final List<String> values = stringList(payload.get(field));
    if (!values.isEmpty() && values.stream().anyMatch(value -> !ObjectId.isValid(value)
        || !allowed.contains(new ObjectId(value)))) {
      payload.put(field, List.of());
      errors.add(new AssistantProposalBatch.FieldError(field,
          "Select records from this family only"));
    }
  }

  private static List<String> stringList(final Object value) {
    if (!(value instanceof List<?> list)) {
      return List.of();
    }
    return list.stream().filter(String.class::isInstance).map(String.class::cast).toList();
  }

  private static String text(final Object value) {
    return value instanceof String string && !string.isBlank() ? string.trim() : null;
  }

  private static void requireRevision(
      final AssistantProposalBatch.Action action, final long version) {
    if (action.revision() != version) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "The action was changed in another request");
    }
  }

  private void requireEnabled() {
    if (!enabled()) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Assistant is unavailable");
    }
  }

  private static Map<String, AssistantProposalBatch.ActionType> toolTypes() {
    final Map<String, AssistantProposalBatch.ActionType> result = new HashMap<>();
    for (final AssistantProposalBatch.ActionType type
        : AssistantProposalBatch.ActionType.values()) {
      result.put(toolName(type), type);
    }
    return Map.copyOf(result);
  }

  private static Map<AssistantProposalBatch.ActionType, Set<String>> payloadFields() {
    final Map<AssistantProposalBatch.ActionType, Set<String>> result = new EnumMap<>(
        AssistantProposalBatch.ActionType.class);
    final Set<String> event = Set.of("type", "title", "startDate", "endDate", "startTime",
        "endTime", "allDay", "parentId", "parentIds", "childIds", "location", "notes",
        "recurringFrequency", "recurringDays");
    result.put(AssistantProposalBatch.ActionType.CREATE_EVENT, event);
    final Set<String> updateEvent = new java.util.HashSet<>(event);
    updateEvent.add("eventId");
    updateEvent.add("targetHint");
    result.put(AssistantProposalBatch.ActionType.UPDATE_EVENT, Set.copyOf(updateEvent));
    result.put(AssistantProposalBatch.ActionType.DELETE_EVENT, Set.of("eventId", "targetHint"));
    result.put(AssistantProposalBatch.ActionType.CREATE_CATEGORY,
        Set.of("name", "icon", "color"));
    result.put(AssistantProposalBatch.ActionType.UPDATE_CATEGORY,
        Set.of("categoryId", "targetHint", "name", "icon", "color"));
    result.put(AssistantProposalBatch.ActionType.DELETE_CATEGORY,
        Set.of("categoryId", "targetHint"));
    result.put(AssistantProposalBatch.ActionType.CREATE_SCHEDULE_CHANGE,
        Set.of("originalEventId", "type", "originalStartDate", "originalEndDate",
            "newStartDate", "newEndDate", "reason"));
    result.put(AssistantProposalBatch.ActionType.WITHDRAW_SCHEDULE_CHANGE,
        Set.of("requestId", "targetHint"));
    result.put(AssistantProposalBatch.ActionType.START_MESSAGE_CONVERSATION,
        Set.of("recipientId", "subject", "message"));
    result.put(AssistantProposalBatch.ActionType.SEND_MESSAGE,
        Set.of("conversationId", "targetHint", "message"));
    result.put(AssistantProposalBatch.ActionType.CREATE_PERMISSION_REQUEST,
        Set.of("subject", "type", "childId", "description"));
    result.put(AssistantProposalBatch.ActionType.CREATE_EXPENSE,
        Set.of("title", "amount", "currency", "category", "childIds", "timing", "date",
            "payerId", "sharePercent", "notes"));
    result.put(AssistantProposalBatch.ActionType.MARK_EXPENSE_PAID,
        Set.of("expenseId", "targetHint", "payerId", "paidOn", "amount", "currency"));
    result.put(AssistantProposalBatch.ActionType.CLAIM_EXPENSE_REIMBURSEMENT,
        Set.of("expenseId", "targetHint", "note"));
    result.put(AssistantProposalBatch.ActionType.CREATE_DOCUMENT,
        Set.of("childIds", "section", "title", "datedOn", "dueOn", "dueKind", "note"));
    result.put(AssistantProposalBatch.ActionType.ADD_DOCUMENT_VERSION,
        Set.of("documentId", "targetHint", "datedOn", "dueOn", "dueKind"));
    result.put(AssistantProposalBatch.ActionType.CREATE_CONCERN,
        Set.copyOf(AssistantInferenceService.CONCERN_FIELDS));
    result.put(AssistantProposalBatch.ActionType.CREATE_CUSTODY_ROTA,
        Set.of("title", "startDate", "endDate", "blocks", "childIds", "notes"));
    final Set<String> contact = Set.copyOf(AssistantInferenceService.CONTACT_FIELDS);
    result.put(AssistantProposalBatch.ActionType.CREATE_CONTACT, contact);
    final Set<String> updateContact = new java.util.HashSet<>(contact);
    updateContact.add("contactId");
    updateContact.add("targetHint");
    result.put(AssistantProposalBatch.ActionType.UPDATE_CONTACT, Set.copyOf(updateContact));
    return Map.copyOf(result);
  }

  private static String toolName(final AssistantProposalBatch.ActionType type) {
    return "propose_" + type.name().toLowerCase(java.util.Locale.ROOT);
  }
}
