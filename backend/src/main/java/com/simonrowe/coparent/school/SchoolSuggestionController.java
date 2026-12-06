package com.simonrowe.coparent.school;

import com.simonrowe.coparent.family.ChildController;
import com.simonrowe.coparent.family.ChildService;
import com.simonrowe.coparent.shared.CoparentIds;
import com.simonrowe.coparent.shared.FamilyPermission;
import com.simonrowe.coparent.shared.RequiresFamilyPermission;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import org.bson.types.ObjectId;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** School events offered to a family, and linking a child to the school calendar. */
@RestController
@RequestMapping("/api/coparent")
public class SchoolSuggestionController {

  private final SchoolSuggestionService service;
  private final ChildService children;
  private final SchoolSuggestionSync sync;
  private final Clock clock;

  public SchoolSuggestionController(final SchoolSuggestionService service,
      final ChildService children, final SchoolSuggestionSync sync, final Clock clock) {
    this.service = service;
    this.children = children;
    this.sync = sync;
    this.clock = clock;
  }

  @RequiresFamilyPermission(FamilyPermission.SCHOOL_SUGGESTIONS)
  @GetMapping("/families/{familyId}/school-suggestions")
  List<SuggestionResponse> waiting(@PathVariable final String familyId) {
    return service.waiting(CoparentIds.parse(familyId)).stream()
        .map(SuggestionResponse::from).toList();
  }

  @RequiresFamilyPermission(FamilyPermission.SCHOOL_SUGGESTIONS)
  @PostMapping("/families/{familyId}/school-suggestions/{suggestionId}/accept")
  SuggestionResponse accept(@PathVariable final String familyId,
      @PathVariable final String suggestionId) {
    return SuggestionResponse.from(service.accept(CoparentIds.parse(familyId),
        CoparentIds.parse(suggestionId)));
  }

  @RequiresFamilyPermission(FamilyPermission.SCHOOL_SUGGESTIONS)
  @PostMapping("/families/{familyId}/school-suggestions/{suggestionId}/dismiss")
  SuggestionResponse dismiss(@PathVariable final String familyId,
      @PathVariable final String suggestionId) {
    return SuggestionResponse.from(service.dismiss(CoparentIds.parse(familyId),
        CoparentIds.parse(suggestionId)));
  }

  @RequiresFamilyPermission(FamilyPermission.SCHOOL_SUGGESTIONS)
  @PostMapping("/families/{familyId}/school-suggestions/{suggestionId}/review")
  SuggestionResponse review(@PathVariable final String familyId,
      @PathVariable final String suggestionId,
      @Validated @RequestBody final ReviewRequest request) {
    return SuggestionResponse.from(service.resolveReview(CoparentIds.parse(familyId),
        CoparentIds.parse(suggestionId), request.action()));
  }

  /**
   * Links a child, then looks for school events for them straight away.
   *
   * <p>Not throttled, deliberately (raised in review on #311). Requests collapse into at most one
   * waiting run, and a run only calls the model for school rows no suggestion holds yet: after
   * the first, every matched row is in the ledger, so saving the link again costs two Mongo reads
   * and no model call. Only rows newly matched by a changed class or year reach the model, once
   * each, which is bounded by the school's own calendar.
   */
  @RequiresFamilyPermission(FamilyPermission.CHILDREN_EDIT)
  @PutMapping("/children/{childId}/school-calendar")
  ChildController.ChildResponse link(@PathVariable final String childId,
      @RequestBody final LinkRequest request) {
    final var saved = children.linkSchoolCalendar(CoparentIds.parse(childId),
        request.classTeacher(), request.yearGroup(),
        LocalDate.now(clock.withZone(SchoolSuggestionSync.LONDON)));
    sync.request();
    return ChildController.ChildResponse.from(saved);
  }

  @RequiresFamilyPermission(FamilyPermission.CHILDREN_EDIT)
  @DeleteMapping("/children/{childId}/school-calendar")
  ChildController.ChildResponse unlink(@PathVariable final String childId) {
    return ChildController.ChildResponse.from(
        children.unlinkSchoolCalendar(CoparentIds.parse(childId)));
  }

  record ReviewRequest(@NotNull SchoolSuggestionService.ReviewAction action) {
  }

  record LinkRequest(String classTeacher, String yearGroup) {
  }

  /** A suggestion as the app shows it. */
  record SuggestionResponse(
      String id,
      String status,
      String review,
      List<String> childIds,
      SchoolEventSuggestion.Details details,
      SchoolEventSuggestion.Details proposed,
      List<String> sourceTitles,
      String calendarEventId
  ) {
    static SuggestionResponse from(final SchoolEventSuggestion suggestion) {
      return new SuggestionResponse(suggestion.id().toHexString(),
          suggestion.status().name().toLowerCase(Locale.ROOT),
          suggestion.review() == null ? null
              : suggestion.review().name().toLowerCase(Locale.ROOT),
          suggestion.childIds().stream().map(ObjectId::toHexString).toList(),
          suggestion.details(), suggestion.proposed(), suggestion.sourceTitles(),
          suggestion.calendarEventId() == null ? null
              : suggestion.calendarEventId().toHexString());
    }
  }
}
