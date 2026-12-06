package com.simonrowe.coparent.viewer;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.shared.CoparentIds;
import com.simonrowe.coparent.shared.FamilyPermission;
import com.simonrowe.coparent.shared.RequiresFamilyPermission;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** HTTP contract for managing family viewers. Inviting one goes through the invitations API. */
@RestController
@RequestMapping("/api/coparent/families/{familyId}/viewers")
public class FamilyViewerController {

  private final FamilyViewerService service;

  public FamilyViewerController(final FamilyViewerService service) {
    this.service = service;
  }

  @GetMapping
  @RequiresFamilyPermission(FamilyPermission.VIEWERS_MANAGE)
  List<ViewerResponse> list(@PathVariable final String familyId) {
    return service.list(CoparentIds.parse(familyId)).stream().map(ViewerResponse::from).toList();
  }

  @PatchMapping("/{viewerId}")
  @RequiresFamilyPermission(FamilyPermission.VIEWERS_MANAGE)
  ViewerResponse update(@PathVariable final String familyId,
      @PathVariable final String viewerId, @RequestBody final UpdateRequest request) {
    return ViewerResponse.from(service.update(CoparentIds.parse(familyId),
        CoparentIds.parse(viewerId), request.relationship(), request.relationshipGiven(),
        request.grants()));
  }

  @PostMapping("/{viewerId}/remove")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @RequiresFamilyPermission(FamilyPermission.VIEWERS_MANAGE)
  void remove(@PathVariable final String familyId, @PathVariable final String viewerId) {
    service.remove(CoparentIds.parse(familyId), CoparentIds.parse(viewerId));
  }

  @PostMapping("/leave")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @RequiresFamilyPermission(FamilyPermission.FAMILY_LEAVE)
  void leave(@PathVariable final String familyId) {
    service.leave(CoparentIds.parse(familyId));
  }

  /**
   * A change to a viewer. {@code relationship} is changed only when the field is present, so
   * sending {@code null} clears it while leaving it out keeps it.
   */
  static final class UpdateRequest {
    private String relationship;
    private boolean relationshipGiven;
    private FamilyViewer.Grants grants;

    public String relationship() {
      return relationship;
    }

    public boolean relationshipGiven() {
      return relationshipGiven;
    }

    public FamilyViewer.Grants grants() {
      return grants;
    }

    public void setRelationship(final String relationship) {
      this.relationship = relationship;
      this.relationshipGiven = true;
    }

    public void setGrants(final FamilyViewer.Grants grants) {
      this.grants = grants;
    }
  }

  /** A viewer on the wire. */
  @JsonInclude(JsonInclude.Include.ALWAYS)
  record ViewerResponse(
      String id,
      String familyId,
      String fullName,
      String email,
      String relationship,
      String status,
      FamilyViewer.Grants grants,
      Instant createdAt,
      Instant acceptedAt
  ) {
    static ViewerResponse from(final FamilyViewer viewer) {
      return new ViewerResponse(viewer.id().toHexString(), viewer.familyId().toHexString(),
          viewer.fullName(), viewer.email(), viewer.relationship(), viewer.status(),
          viewer.grants(), viewer.createdAt(), viewer.acceptedAt());
    }
  }
}
