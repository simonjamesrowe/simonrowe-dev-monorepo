package com.simonrowe.coparent.invitation;

import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.passkey.PasskeyController;
import com.simonrowe.coparent.shared.CoparentIds;
import com.simonrowe.coparent.shared.FamilyPermission;
import com.simonrowe.coparent.shared.NoFamilyScope;
import com.simonrowe.coparent.shared.RequiresFamilyPermission;
import com.simonrowe.coparent.viewer.FamilyViewerService;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** HTTP contract for redacted invitation lifecycle operations. */
@RestController
@RequestMapping("/api/coparent")
public class InvitationController {

  /** Previews per minute, across everyone. */
  static final int PREVIEWS_PER_MINUTE = 60;

  private final InvitationService service;
  private final InvitationHistoryService history;
  private final JoinProof proof;
  private final Bucket previews = Bucket.builder()
      .addLimit(Bandwidth.builder()
          .capacity(PREVIEWS_PER_MINUTE)
          .refillGreedy(PREVIEWS_PER_MINUTE, Duration.ofMinutes(1))
          .build())
      .build();

  public InvitationController(
      final InvitationService service,
      final InvitationHistoryService history,
      final JoinProof proof) {
    this.service = service;
    this.history = history;
    this.proof = proof;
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

  /**
   * Every send, copied link, opening and outcome of one invitation, with counts. Only for whoever
   * may resend it: never the invitee, never a viewer.
   */
  @RequiresFamilyPermission(FamilyPermission.INVITE)
  @GetMapping("/invitations/{invitationId}/history")
  InvitationHistoryService.History history(@PathVariable final String invitationId) {
    return history.history(CoparentIds.parse(invitationId));
  }

  @RequiresFamilyPermission(FamilyPermission.INVITE)
  @PostMapping("/invitations/{invitationId}/cancel")
  InvitationResponse cancel(@PathVariable final String invitationId) {
    return InvitationResponse.from(service.cancel(CoparentIds.parse(invitationId)));
  }

  /**
   * Joins a family, with the emailed link ({@code token}) or, for a person who signed in with
   * the invited address and has no link, one of {@link #mine} ({@code invitationId}). Outside the
   * passkey lock, so a person joins before they add a passkey: see {@link JoinProof} for what it
   * asks for instead.
   */
  @NoFamilyScope("the token names the family, and only its invitee can use it")
  @PostMapping("/invitations/accept")
  AcceptanceResponse accept(
      @Valid @RequestBody final AcceptInvitationRequest request,
      @RequestHeader(value = PasskeyController.UNLOCK_HEADER, required = false)
      final String unlockToken) {
    final boolean byLink = request.token() != null && !request.token().isBlank();
    final boolean byId = request.invitationId() != null && !request.invitationId().isBlank();
    if (byLink == byId) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Send the invitation link's token or an invitation id");
    }
    final InvitationService.Acceptance acceptance;
    if (byLink) {
      proof.requireForLink(unlockToken, request.idToken());
      acceptance = service.accept(request.token());
    } else {
      acceptance = service.acceptPending(CoparentIds.parse(request.invitationId()),
          proof.verifiedEmail(request.idToken()));
    }
    return new AcceptanceResponse("Invitation accepted successfully",
        InvitationResponse.from(acceptance.invitation()),
        new FamilySummary(acceptance.family().id().toHexString(), acceptance.family().name()));
  }

  /**
   * What the invitation page shows before sign-in. Public, and a POST so the token travels in
   * the body, never in a URL an access log would keep. One global bucket caps it: no visitor
   * address reaches the backend, and a token cannot be guessed anyway.
   */
  @NoFamilyScope("public: the token names the one invitation it previews")
  @PostMapping("/invitations/preview")
  InvitationService.InvitationPreview preview(@RequestBody final PreviewRequest request) {
    if (!previews.tryConsume(1)) {
      throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
          "Too many requests just now. Try again in a minute.");
    }
    return service.preview(request == null ? null : request.token());
  }

  /** Pending invitations to the caller's own email address. */
  @NoFamilyScope("the caller's own invitations, found by their verified email")
  @GetMapping("/invitations/mine")
  List<InvitationService.PendingInvitation> mine() {
    return service.pendingForMe();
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

  /** One of {@code token} or {@code invitationId}; {@code idToken} proves a fresh sign-in. */
  record AcceptInvitationRequest(
      @Size(max = 100) String token,
      @Size(max = 64) String invitationId,
      @Size(max = 8192) String idToken) {
  }

  record PreviewRequest(String token) {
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
