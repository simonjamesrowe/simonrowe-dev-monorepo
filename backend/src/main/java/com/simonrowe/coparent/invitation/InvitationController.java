package com.simonrowe.coparent.invitation;

import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.shared.CoparentIds;
import com.simonrowe.coparent.shared.FamilyPermission;
import com.simonrowe.coparent.shared.NoFamilyScope;
import com.simonrowe.coparent.shared.RequiresFamilyPermission;
import com.simonrowe.coparent.viewer.FamilyViewerService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** HTTP contract for redacted invitation lifecycle operations. */
@RestController
@RequestMapping("/api/coparent")
public class InvitationController {

  private final InvitationService service;

  public InvitationController(final InvitationService service) {
    this.service = service;
  }

  @RequiresFamilyPermission(FamilyPermission.INVITE)
  @PostMapping("/families/{familyId}/invitations")
  @ResponseStatus(HttpStatus.CREATED)
  InvitationResponse create(
      @PathVariable final String familyId,
      @Valid @RequestBody final CreateInvitationRequest request) {
    return InvitationResponse.from(service.create(CoparentIds.parse(familyId), request.email(),
        request.role(), request.name(), request.relationship(), request.grants()));
  }

  @RequiresFamilyPermission(FamilyPermission.INVITATIONS_READ)
  @GetMapping("/families/{familyId}/invitations")
  List<InvitationResponse> list(@PathVariable final String familyId) {
    return service.list(CoparentIds.parse(familyId)).stream()
        .map(InvitationResponse::from).toList();
  }

  @RequiresFamilyPermission(FamilyPermission.INVITE)
  @PostMapping("/invitations/{invitationId}/resend")
  InvitationResponse resend(@PathVariable final String invitationId) {
    return InvitationResponse.from(service.resend(CoparentIds.parse(invitationId)));
  }

  /**
   * Primary parent only. Sends a co-parent's invitation to a new address, keeping the parent it
   * reserved, so nothing logged against them is lost.
   */
  @RequiresFamilyPermission(FamilyPermission.INVITE)
  @PostMapping("/invitations/{invitationId}/email")
  InvitationResponse changeEmail(
      @PathVariable final String invitationId,
      @Valid @RequestBody final ChangeInvitationEmailRequest request) {
    return InvitationResponse.from(
        service.changeEmail(CoparentIds.parse(invitationId), request.email()));
  }

  /** Primary parent only; the one response that carries the token, so it is never listed. */
  @RequiresFamilyPermission(FamilyPermission.INVITE)
  @GetMapping("/invitations/{invitationId}/link")
  InvitationService.InvitationLink link(@PathVariable final String invitationId) {
    return service.link(CoparentIds.parse(invitationId));
  }

  @RequiresFamilyPermission(FamilyPermission.INVITE)
  @PostMapping("/invitations/{invitationId}/cancel")
  InvitationResponse cancel(@PathVariable final String invitationId) {
    return InvitationResponse.from(service.cancel(CoparentIds.parse(invitationId)));
  }

  @NoFamilyScope("the token names the family, and only its invitee can use it")
  @PostMapping("/invitations/accept")
  AcceptanceResponse accept(@Valid @RequestBody final AcceptInvitationRequest request) {
    final InvitationService.Acceptance acceptance = service.accept(request.token());
    return new AcceptanceResponse("Invitation accepted successfully",
        InvitationResponse.from(acceptance.invitation()),
        new FamilySummary(acceptance.family().id().toHexString(), acceptance.family().name()));
  }

  /**
   * {@code name} is optional: without it the invited person is named from their email.
   * {@code relationship} ("Grandma") and {@code grants} apply to a viewer invitation only.
   */
  record CreateInvitationRequest(
      @NotBlank @Email String email,
      @NotBlank String role,
      @Size(max = InvitedParents.MAX_NAME) String name,
      @Size(max = FamilyViewerService.MAX_RELATIONSHIP) String relationship,
      FamilyViewer.Grants grants) {
  }

  record AcceptInvitationRequest(@NotBlank String token) {
  }

  record ChangeInvitationEmailRequest(@NotBlank @Email String email) {
  }

  record FamilySummary(String id, String name) {
  }

  record AcceptanceResponse(
      String message,
      InvitationResponse invitation,
      FamilySummary family
  ) {
  }

  record InvitationResponse(
      String id,
      String familyId,
      String email,
      String role,
      String status,
      Instant sentAt,
      Instant expiresAt,
      Instant acceptedAt,
      Instant canceledAt
  ) {
    static InvitationResponse from(final Invitation invitation) {
      return new InvitationResponse(invitation.id().toHexString(),
          invitation.familyId().toHexString(), invitation.email(), invitation.role(),
          invitation.status(), invitation.sentAt(), invitation.expiresAt(),
          invitation.acceptedAt(), invitation.canceledAt());
    }
  }
}
