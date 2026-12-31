package com.simonrowe.coparent.learning;

import com.simonrowe.brainwave.LearningReports.Detail;
import com.simonrowe.brainwave.Praises.SentPraise;
import com.simonrowe.coparent.learning.LearningService.LearningView;
import com.simonrowe.coparent.shared.CoparentIds;
import com.simonrowe.coparent.shared.FamilyPermission;
import com.simonrowe.coparent.shared.RequiresFamilyPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** How the linked children are getting on in the learning game, and telling them well done. */
@RestController
@RequestMapping("/api/coparent/families/{familyId}/learning")
public class LearningController {

  private final LearningService service;

  public LearningController(final LearningService service) {
    this.service = service;
  }

  /** A message for a child, and how the child knows whoever it is from. */
  record NewPraise(String text, String signed) {
  }

  /** Whether the caller wants the weekly email. */
  record WeeklyEmail(@NotNull Boolean on) {
  }

  /** The linked children and their weeks. Empty when none is linked. */
  @RequiresFamilyPermission(FamilyPermission.LEARNING)
  @GetMapping
  LearningView week(@PathVariable final String familyId) {
    return service.week(CoparentIds.parse(familyId));
  }

  @RequiresFamilyPermission(FamilyPermission.LEARNING)
  @GetMapping("/{childId}")
  Detail detail(@PathVariable final String familyId, @PathVariable final String childId) {
    return service.detail(CoparentIds.parse(familyId), CoparentIds.parse(childId));
  }

  @RequiresFamilyPermission(FamilyPermission.LEARNING)
  @GetMapping("/{childId}/praise")
  List<SentPraise> praise(@PathVariable final String familyId,
      @PathVariable final String childId) {
    return service.praise(CoparentIds.parse(familyId), CoparentIds.parse(childId));
  }

  @RequiresFamilyPermission(FamilyPermission.LEARNING)
  @PostMapping("/{childId}/praise")
  List<SentPraise> praise(@PathVariable final String familyId,
      @PathVariable final String childId, @RequestBody final NewPraise request) {
    return service.praise(CoparentIds.parse(familyId), CoparentIds.parse(childId),
        request.text(), request.signed());
  }

  /** Turns the weekly email on or off for the caller alone. */
  @RequiresFamilyPermission(FamilyPermission.LEARNING)
  @PutMapping("/email")
  LearningView email(@PathVariable final String familyId,
      @Valid @RequestBody final WeeklyEmail request) {
    return service.email(CoparentIds.parse(familyId), request.on());
  }
}
