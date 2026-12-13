package com.simonrowe.coparent.invitation;

import com.simonrowe.coparent.model.Family;
import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.CoparentAuditService;
import com.simonrowe.coparent.persistence.FamilyRepository;
import com.simonrowe.coparent.persistence.FamilyViewerRepository;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.CoparentIdentity;
import com.simonrowe.coparent.shared.FamilyPermission;
import com.simonrowe.coparent.shared.FamilyRole;
import com.simonrowe.coparent.viewer.FamilyViewerService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Secure invitation lifecycle, including atomic single-use acceptance. */
@Service
public class InvitationService {

  private static final Logger log = LoggerFactory.getLogger(InvitationService.class);
  private static final String PENDING = "pending";
  private static final String VIEWER = FamilyRole.VIEWER.value();
  /** Statuses an invitation can be sent to a different address from: not yet accepted. */
  private static final List<String> CHANGEABLE = List.of(PENDING, "expired", "canceled");

  private final InvitationRepository invitations;
  private final FamilyRepository families;
  private final ParentRepository parents;
  private final CoparentAccessPolicy access;
  private final CoparentIdentity identity;
  private final CoparentAuditService audits;
  private final InvitationMailer mailer;
  private final InvitedParents invitedParents;
  private final FamilyViewerService viewerService;
  private final FamilyViewerRepository viewers;
  private final MongoTemplate mongoTemplate;
  private final InvitationHistoryService history;

  /** Creates the invitation service with persistence, security and delivery dependencies. */
  public InvitationService(
      final InvitationRepository invitations,
      final FamilyRepository families,
      final ParentRepository parents,
      final CoparentAccessPolicy access,
      final CoparentIdentity identity,
      final CoparentAuditService audits,
      final InvitationMailer mailer,
      final InvitedParents invitedParents,
      final FamilyViewerService viewerService,
      final FamilyViewerRepository viewers,
      @Qualifier("coparentMongoTemplate") final MongoTemplate mongoTemplate,
      final InvitationHistoryService history) {
    this.invitations = invitations;
    this.families = families;
    this.parents = parents;
    this.access = access;
    this.identity = identity;
    this.audits = audits;
    this.mailer = mailer;
    this.invitedParents = invitedParents;
    this.viewerService = viewerService;
    this.viewers = viewers;
    this.mongoTemplate = mongoTemplate;
    this.history = history;
  }

  /** Creates a seven-day invitation for a non-member email, with no name given. */
  public Invitation create(final ObjectId familyId, final String rawEmail, final String role) {
    return create(familyId, rawEmail, role, null);
  }

  /**
   * Creates a seven-day invitation for a non-member email, and reserves the invited parent so
   * shared expenses can name them before they accept. {@code name} is optional.
   */
  public Invitation create(
      final ObjectId familyId,
      final String rawEmail,
      final String role,
      final String name) {
    return create(familyId, rawEmail, role, name, null, null);
  }

  /**
   * Creates a seven-day invitation. A parent invitation (primary-only) reserves the invited
   * parent so shared expenses can name them before they accept; a viewer invitation (either
   * parent) reserves the viewer with their relationship and grants, and tells the other parent.
   * {@code name}, {@code relationship} and {@code grants} are optional; the last two apply to
   * viewers only.
   */
  public Invitation create(
      final ObjectId familyId,
      final String rawEmail,
      final String role,
      final String name,
      final String relationship,
      final FamilyViewer.Grants grants) {
    validateRole(role);
    final boolean viewer = VIEWER.equals(role);
    final Parent inviter = access.requireParent(familyId, permissionToInvite(role));
    final Family family = requireFamily(familyId);
    final String email = normaliseEmail(rawEmail);
    if (name != null && name.strip().length() > InvitedParents.MAX_NAME) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Keep the name to %d characters".formatted(InvitedParents.MAX_NAME));
    }
    if (parents.existsByFamilyIdAndEmailIgnoreCaseAndStatus(
        familyId, email, CoparentAccessPolicy.ACTIVE)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "This email is already a member of this family");
    }
    if (viewer && parents.existsByFamilyIdAndEmailIgnoreCaseAndStatus(
        familyId, email, CoparentAccessPolicy.INVITED)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "This email has been invited as a parent");
    }
    if (!viewer && viewers.findByFamilyIdAndEmail(familyId, email)
        .filter(existing -> FamilyViewer.ACTIVE.equals(existing.status())).isPresent()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "This person views the family. Remove them as a viewer first");
    }
    if (invitations.existsByFamilyIdAndEmailAndStatus(familyId, email, PENDING)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "A pending invitation already exists for this email");
    }
    final FamilyViewer reservedViewer = viewer
        ? viewerService.reserve(inviter, email, name, relationship, grants) : null;
    final Instant now = Instant.now();
    final Invitation saved = invitations.save(new Invitation(null, familyId, email, role, PENDING,
        UUID.randomUUID().toString(), now, now.plus(7, ChronoUnit.DAYS), null, null, null, null,
        now, now, inviter.id()));
    final List<ObjectId> invitationIds = new ArrayList<>(family.invitationIds());
    invitationIds.add(saved.id());
    families.save(new Family(family.id(), family.name(), family.timeZone(), family.parentIds(),
        family.childIds(), invitationIds, family.deletedAt(), family.createdAt(), now));
    if (viewer) {
      viewerService.notifyOtherParents(inviter, reservedViewer);
    } else {
      invitedParents.reserve(familyId, email, role, name, now);
    }
    final InvitationMailer.Delivery delivery = deliver(saved, inviter, family);
    audits.record(familyId, "invitation", saved.id(), "create",
        Map.of("email", email, "role", role, "expiresAt", saved.expiresAt(),
            InvitationHistoryService.DELIVERY, delivery.value()));
    return saved;
  }

  /** Lists family invitations with expired pending rows normalised first. */
  public List<Invitation> list(final ObjectId familyId) {
    access.require(familyId, FamilyPermission.INVITATIONS_READ);
    return invitations.findByFamilyIdOrderBySentAtDesc(familyId).stream()
        .map(this::expireIfRequired)
        .toList();
  }

  /** Rotates the secret and validity window for an eligible invitation. */
  public Invitation resend(final ObjectId invitationId) {
    final Invitation current = requireInvitation(invitationId);
    final Parent inviter = requireInviter(current);
    final Family family = requireFamily(current.familyId());
    if (!List.of(PENDING, "expired").contains(current.status())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Only pending or expired invitations can be resent");
    }
    final Instant now = Instant.now();
    final Invitation saved = invitations.save(new Invitation(current.id(), current.familyId(),
        current.email(), current.role(), PENDING, UUID.randomUUID().toString(), now,
        now.plus(7, ChronoUnit.DAYS), null, null, null, null, current.createdAt(), now,
        inviter.id()));
    if (VIEWER.equals(saved.role())) {
      viewerService.reopen(saved.familyId(), saved.email());
    } else {
      invitedParents.reserve(saved.familyId(), saved.email(), saved.role(), null, now);
    }
    final InvitationMailer.Delivery delivery = deliver(saved, inviter, family);
    audits.record(saved.familyId(), "invitation", saved.id(), "resend",
        Map.of("expiresAt", saved.expiresAt(), InvitationHistoryService.DELIVERY,
            delivery.value()));
    return saved;
  }

  /**
   * Sends a co-parent's invitation to a different address, for someone who was invited at an
   * address they no longer use. Unlike cancelling and inviting again, which reserves a second
   * parent, this moves the parent already reserved, so every expense, custody block and message
   * that names them stays theirs. The invitation keeps its id and gets a new token, so a link
   * sent to the old address stops working. Primary parent only, like inviting.
   *
   * <p>A viewer's invitation is refused: a viewer owns nothing, so cancelling and inviting the
   * new address loses nothing.
   */
  public Invitation changeEmail(final ObjectId invitationId, final String rawEmail) {
    final Invitation current = requireInvitation(invitationId);
    final Parent inviter = requireInviter(current);
    if (VIEWER.equals(current.role())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Cancel a viewer's invitation and invite their new address instead");
    }
    if (!CHANGEABLE.contains(current.status())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Only an invitation that has not been accepted can go to a different address");
    }
    final Family family = requireFamily(current.familyId());
    final ObjectId familyId = current.familyId();
    final String email = normaliseEmail(rawEmail);
    if (email.equals(current.email())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "The invitation already goes to that address. Resend it instead");
    }
    if (parents.existsByFamilyIdAndEmailIgnoreCaseAndStatus(
        familyId, email, CoparentAccessPolicy.ACTIVE)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "This email is already a member of this family");
    }
    if (parents.existsByFamilyIdAndEmailIgnoreCaseAndStatus(
        familyId, email, CoparentAccessPolicy.INVITED)
        || parents.existsByFamilyIdAndEmailIgnoreCaseAndStatus(
        familyId, email, CoparentAccessPolicy.UNINVITED)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Another invitation was sent to this address. Resend that one instead");
    }
    if (viewers.findByFamilyIdAndEmail(familyId, email)
        .filter(existing -> FamilyViewer.ACTIVE.equals(existing.status())).isPresent()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "This person views the family. Remove them as a viewer first");
    }
    if (invitations.existsByFamilyIdAndEmailAndStatus(familyId, email, PENDING)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "A pending invitation already exists for this email");
    }
    final Instant now = Instant.now();
    // The invitation moves first, guarded on its status and rotating its token, so the old
    // address cannot accept it after the reserved parent has moved to the new one.
    final Invitation saved = mongoTemplate.findAndModify(
        Query.query(Criteria.where("_id").is(current.id()).and("status").in(CHANGEABLE)),
        new Update().set("email", email).set("status", PENDING)
            .set("token", UUID.randomUUID().toString()).set("sentAt", now)
            .set("expiresAt", now.plus(7, ChronoUnit.DAYS)).unset("canceledAt")
            .set("invitedBy", inviter.id()).set("updatedAt", now),
        FindAndModifyOptions.options().returnNew(true), Invitation.class);
    if (saved == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "This invitation was accepted or changed meanwhile");
    }
    if (!invitedParents.changeEmail(familyId, current.email(), email, current.role(), now)) {
      // Only reachable in a race with another invitation to the new address (the checks above
      // refuse it otherwise). Put the invitation back as it was, guarded on the token issued
      // above, or its new link would adopt that other invitation's reserved parent on accept.
      restore(current, saved.token());
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "Another invitation was sent to this address. Resend that one instead");
    }
    final InvitationMailer.Delivery delivery = deliver(saved, inviter, family);
    audits.record(familyId, "invitation", saved.id(), "change-email",
        Map.of("email", email, "previousEmail", current.email(), "expiresAt", saved.expiresAt(),
            InvitationHistoryService.DELIVERY, delivery.value()));
    return saved;
  }

  private void restore(final Invitation previous, final String issuedToken) {
    final Update update = new Update().set("email", previous.email())
        .set("status", previous.status()).set("token", previous.token())
        .set("sentAt", previous.sentAt()).set("expiresAt", previous.expiresAt())
        .set("updatedAt", previous.updatedAt());
    if (previous.canceledAt() == null) {
      update.unset("canceledAt");
    } else {
      update.set("canceledAt", previous.canceledAt());
    }
    mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(previous.id())
        .and("token").is(issuedToken)), update, Invitation.class);
  }

  /**
   * The current accept link for a pending invitation, for the primary parent to pass on by
   * hand (a message app, say) when the email has not arrived. The token is not rotated, so the
   * emailed link keeps working too; a resend rotates it and this link stops working.
   *
   * <p>Handing the token to the primary parent opens nothing new: they invited this address,
   * and {@link #accept} still refuses anyone signed in with a different email.
   */
  public InvitationLink link(final ObjectId invitationId) {
    final Invitation current = requireInvitation(invitationId);
    requireInviter(current);
    final Invitation invitation = expireIfRequired(current);
    if ("expired".equals(invitation.status())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "This invitation has expired. Resend it to get a new link");
    }
    if (!PENDING.equals(invitation.status())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Only a pending invitation has a link to share");
    }
    audits.record(invitation.familyId(), "invitation", invitation.id(), "copy-link", Map.of());
    return new InvitationLink(mailer.acceptUrl(invitation.token()), invitation.email(),
        invitation.expiresAt());
  }

  /** Cancels a pending invitation. */
  public Invitation cancel(final ObjectId invitationId) {
    final Invitation current = requireInvitation(invitationId);
    requireInviter(current);
    if (!PENDING.equals(current.status())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Only pending invitations can be canceled");
    }
    final Instant now = Instant.now();
    final Invitation saved = invitations.save(new Invitation(current.id(), current.familyId(),
        current.email(), current.role(), "canceled", current.token(), current.sentAt(),
        current.expiresAt(), null, now, null, null, current.createdAt(), now,
        current.invitedBy()));
    if (VIEWER.equals(saved.role())) {
      viewerService.retire(saved.familyId(), saved.email());
    } else {
      invitedParents.retire(saved.familyId(), saved.email(), now);
    }
    audits.record(saved.familyId(), "invitation", saved.id(), "cancel", Map.of());
    return saved;
  }

  /** Atomically consumes a token, then idempotently links the intended authenticated parent. */
  public Acceptance accept(final String token) {
    if (token == null || token.isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invitation token is required");
    }
    Invitation invitation = invitations.findByToken(token)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "Invalid or expired invitation token"));
    if (!invitation.email().equalsIgnoreCase(identity.email())) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,
          "This invitation was sent to a different email address");
    }
    if (VIEWER.equals(invitation.role()) && parents.findByFamilyIdAndAuth0IdAndStatus(
        invitation.familyId(), identity.subject(), CoparentAccessPolicy.ACTIVE).isPresent()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "You are already a parent in this family");
    }
    final Instant now = Instant.now();
    if (PENDING.equals(invitation.status()) && !invitation.expiresAt().isAfter(now)) {
      invitations.save(withStatus(invitation, "expired", now));
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invitation has expired");
    }
    boolean justAccepted = false;
    if (PENDING.equals(invitation.status())) {
      invitation = mongoTemplate.findAndModify(
          Query.query(Criteria.where("_id").is(invitation.id()).and("token").is(token)
              .and("status").is(PENDING).and("expiresAt").gt(now)),
          new Update().set("status", "accepted").set("acceptedAt", now)
              .set("acceptedByAuth0Id", identity.subject()).set("updatedAt", now),
          FindAndModifyOptions.options().returnNew(true), Invitation.class);
      if (invitation == null) {
        // Consumed by someone else, or resent or moved to another address since it was read:
        // a rotated token finds nothing.
        invitation = invitations.findByToken(token)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Invitation has already been used or canceled"));
      } else {
        justAccepted = true;
      }
    }
    if (!"accepted".equals(invitation.status())
        || !identity.subject().equals(invitation.acceptedByAuth0Id())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
          "Invitation has already been used or canceled");
    }

    final Family family = requireFamily(invitation.familyId());
    if (VIEWER.equals(invitation.role())) {
      return acceptAsViewer(invitation, family, justAccepted);
    }
    Parent parent = parents.findByFamilyIdAndAuth0IdAndStatus(
        family.id(), identity.subject(), CoparentAccessPolicy.ACTIVE).orElse(null);
    if (parent == null) {
      parent = adoptInvitedParent(family, invitation, now);
    }
    if (parent == null) {
      final Parent unassigned = parents.findFirstByAuth0IdAndFamilyIdIsNull(identity.subject())
          .orElse(null);
      parent = parents.save(new Parent(unassigned == null ? null : unassigned.id(),
          identity.subject(), family.id(), defaultName(unassigned), identity.email(),
          invitation.role(), CoparentAccessPolicy.ACTIVE,
          unassigned == null ? null : unassigned.color(),
          unassigned == null ? null : unassigned.avatarUrl(), now,
          unassigned == null ? now : unassigned.createdAt(), now));
    }
    // Someone who viewed the family and is now a parent of it stops being a viewer: one person,
    // one membership.
    mongoTemplate.updateMulti(Query.query(Criteria.where("familyId").is(family.id())
            .and("auth0Id").is(identity.subject()).and("status").is(FamilyViewer.ACTIVE)),
        new Update().set("status", FamilyViewer.REMOVED).set("removedAt", now)
            .set("updatedAt", now), FamilyViewer.class);
    if (!family.parentIds().contains(parent.id())) {
      final List<ObjectId> parentIds = new ArrayList<>(family.parentIds());
      parentIds.add(parent.id());
      families.save(new Family(family.id(), family.name(), family.timeZone(), parentIds,
          family.childIds(), family.invitationIds(), family.deletedAt(), family.createdAt(), now));
    }
    if (!parent.id().equals(invitation.acceptedParentId())) {
      invitation = invitations.save(new Invitation(invitation.id(), invitation.familyId(),
          invitation.email(), invitation.role(), invitation.status(), invitation.token(),
          invitation.sentAt(), invitation.expiresAt(), invitation.acceptedAt(), null,
          identity.subject(), parent.id(), invitation.createdAt(), now, invitation.invitedBy()));
    }
    audits.record(family.id(), "invitation", invitation.id(), "accept",
        Map.of("parentId", parent.id().toHexString()));
    if (justAccepted) {
      announceJoin(family, invitation, parent.fullName());
    }
    return new Acceptance(invitation, family);
  }

  /**
   * Makes the caller a viewer of the family. Unlike a parent, a viewer is not added to the
   * family's parent list and their own profile, if any, is kept: it is their profile for their
   * own family, should they make one.
   */
  private Acceptance acceptAsViewer(final Invitation invitation, final Family family,
      final boolean justAccepted) {
    final Parent profile = parents.findFirstByAuth0IdAndFamilyIdIsNull(identity.subject())
        .orElse(null);
    final FamilyViewer viewer = viewerService.adopt(invitation, identity.subject(),
        profile == null ? null : profile.fullName());
    audits.record(family.id(), "invitation", invitation.id(), "accept",
        Map.of("viewerId", viewer.id().toHexString()));
    if (justAccepted) {
      announceJoin(family, invitation, viewer.fullName());
    }
    return new Acceptance(invitation, family);
  }

  /** The inviting parent for an existing invitation: either parent for a viewer, else primary. */
  private Parent requireInviter(final Invitation invitation) {
    return access.requireParent(invitation.familyId(), permissionToInvite(invitation.role()));
  }

  static FamilyPermission permissionToInvite(final String role) {
    return VIEWER.equals(role) ? FamilyPermission.VIEWERS_MANAGE
        : FamilyPermission.COPARENT_INVITE;
  }

  /**
   * Turns the parent reserved at invite time into the caller's membership, keeping its id, so
   * every expense logged against it is theirs. Their own profile from first sign-in, if any,
   * supplies the name, colour and avatar and is then removed: it belongs to no family, so
   * nothing refers to it. Null when no invited parent was reserved for this email.
   */
  private Parent adoptInvitedParent(
      final Family family,
      final Invitation invitation,
      final Instant now) {
    final Parent invited = parents.findFirstByFamilyIdAndEmailAndStatus(
        family.id(), invitation.email(), CoparentAccessPolicy.INVITED).orElse(null);
    if (invited == null) {
      return null;
    }
    final Parent unassigned = parents.findFirstByAuth0IdAndFamilyIdIsNull(identity.subject())
        .orElse(null);
    final String name = unassigned != null && unassigned.fullName() != null
        && !unassigned.fullName().isBlank() ? unassigned.fullName() : invited.fullName();
    final Parent adopted = parents.save(new Parent(invited.id(), identity.subject(), family.id(),
        name, identity.email(), invitation.role(), CoparentAccessPolicy.ACTIVE,
        unassigned == null ? invited.color() : unassigned.color(),
        unassigned == null ? invited.avatarUrl() : unassigned.avatarUrl(), now,
        invited.createdAt(), now));
    if (unassigned != null) {
      parents.deleteById(unassigned.id());
    }
    return adopted;
  }

  private InvitationMailer.Delivery deliver(
      final Invitation invitation,
      final Parent inviter,
      final Family family) {
    final InvitationMailer.Delivery delivery = mailer.send(new InvitationMailer.Invite(
        invitation.email(), inviter.fullName(), inviter.email(), family.name(),
        invitation.role(), mailer.acceptUrl(invitation.token()), invitation.expiresAt()));
    if (delivery == InvitationMailer.Delivery.FAILED) {
      log.warn("CoParent invitation {} stored but email delivery failed", invitation.id());
    }
    return delivery;
  }

  /**
   * Tells the family's other active parents that someone joined, once: only the request that
   * moved the invitation from pending sends it, so accepting again (an idempotent retry) is
   * silent.
   */
  private void announceJoin(final Family family, final Invitation invitation,
      final String joinerName) {
    final String name = joinerName == null || joinerName.isBlank()
        ? invitation.email() : joinerName.strip();
    parents.findByFamilyIdAndStatus(family.id(), CoparentAccessPolicy.ACTIVE).stream()
        .filter(parent -> !identity.subject().equals(parent.auth0Id()))
        .forEach(parent -> mailer.joined(new InvitationMailer.Joined(parent.email(),
            parent.fullName(), name, family.name(), invitation.role())));
  }

  /**
   * What the invitation page shows before anyone signs in: who invited whom to which family,
   * and whether the link still works. Public, because the person holding the link has not
   * signed in yet; the token is a random UUID, so it names exactly one invitation and cannot be
   * guessed. The invited address is returned in full so the sign-up form can be prefilled with
   * it: whoever holds the token was sent it at that address.
   */
  public InvitationPreview preview(final String token) {
    if (token == null || token.isBlank() || token.length() > 100) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND,
          "This invitation link no longer works");
    }
    final Invitation invitation = invitations.findByToken(token.strip())
        .map(this::expireIfRequired)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "This invitation link no longer works"));
    final Family family = requireFamily(invitation.familyId());
    history.recordOpened(invitation);
    return new InvitationPreview(invitation.status(), family.name(),
        inviterName(invitation), invitation.role(), invitation.email(),
        invitation.expiresAt());
  }

  /**
   * Pending invitations sent to the caller's email address, for families they are not already
   * in. This is the safety net for an invitation link that was lost on the way (a sign-in that
   * failed, an older email whose link a resend replaced, or signing in from the home page): the
   * person signs in with the address and the invitation is waiting for them.
   */
  public List<PendingInvitation> pendingForMe() {
    final String email = identity.emailOrNull();
    if (email == null) {
      return List.of();
    }
    final Instant now = Instant.now();
    return invitations.findByEmailAndStatus(email, PENDING).stream()
        .filter(invitation -> invitation.expiresAt().isAfter(now))
        .filter(invitation -> parents.findByFamilyIdAndAuth0IdAndStatus(invitation.familyId(),
            identity.subject(), CoparentAccessPolicy.ACTIVE).isEmpty())
        .flatMap(invitation -> families.findByIdAndDeletedAtIsNull(invitation.familyId())
            .map(family -> new PendingInvitation(invitation.id().toHexString(), family.name(),
                inviterName(invitation), invitation.role(), invitation.expiresAt()))
            .stream())
        .toList();
  }

  /**
   * Accepts one of {@link #pendingForMe}, with no link. The link is what proved the person
   * reads the invited mailbox; without it, Auth0 has to: {@code verifiedEmail} is the address
   * an ID token from a sign-in moments ago says Auth0 verified, and it must be the invited one.
   */
  public Acceptance acceptPending(final ObjectId invitationId, final String verifiedEmail) {
    final Invitation invitation = invitations.findById(invitationId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "Invitation not found"));
    if (verifiedEmail == null || !invitation.email().equalsIgnoreCase(verifiedEmail)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,
          "Use the link in your invitation email, or sign in with the address it was sent to");
    }
    return accept(invitation.token());
  }

  private String inviterName(final Invitation invitation) {
    if (invitation.invitedBy() != null) {
      final String name = parents.findById(invitation.invitedBy())
          .map(Parent::fullName).filter(value -> value != null && !value.isBlank())
          .orElse(null);
      if (name != null) {
        return name;
      }
    }
    // Invitations sent before the inviter was recorded: the family's primary parent sent them.
    return parents.findByFamilyIdAndStatus(invitation.familyId(), CoparentAccessPolicy.ACTIVE)
        .stream().filter(parent -> "primary".equals(parent.role()))
        .map(Parent::fullName).filter(value -> value != null && !value.isBlank())
        .findFirst().orElse(null);
  }

  private Invitation requireInvitation(final ObjectId invitationId) {
    final Invitation invitation = invitations.findById(invitationId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "Invitation not found"));
    access.require(invitation.familyId(), FamilyPermission.INVITATIONS_READ);
    return invitation;
  }

  private Family requireFamily(final ObjectId familyId) {
    return families.findByIdAndDeletedAtIsNull(familyId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Family not found"));
  }

  private Invitation expireIfRequired(final Invitation invitation) {
    if (PENDING.equals(invitation.status()) && !invitation.expiresAt().isAfter(Instant.now())) {
      return invitations.save(withStatus(invitation, "expired", Instant.now()));
    }
    return invitation;
  }

  private static Invitation withStatus(
      final Invitation current,
      final String status,
      final Instant now) {
    return new Invitation(current.id(), current.familyId(), current.email(), current.role(), status,
        current.token(), current.sentAt(), current.expiresAt(), current.acceptedAt(),
        current.canceledAt(), current.acceptedByAuth0Id(), current.acceptedParentId(),
        current.createdAt(), now, current.invitedBy());
  }

  private static String defaultName(final Parent unassigned) {
    if (unassigned != null && !unassigned.fullName().isBlank()) {
      return unassigned.fullName();
    }
    return "";
  }

  private static String normaliseEmail(final String email) {
    final String normalised = email == null ? "" : email.trim().toLowerCase();
    final int at = normalised.indexOf('@');
    final int dot = normalised.indexOf('.', at + 2);
    final boolean hasOneAt = at > 0 && at == normalised.lastIndexOf('@');
    final boolean hasDomain = dot > at + 1 && dot < normalised.length() - 1;
    final boolean hasWhitespace = normalised.chars().anyMatch(Character::isWhitespace);
    if (!hasOneAt || !hasDomain || hasWhitespace) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid email address");
    }
    return normalised;
  }

  private static void validateRole(final String role) {
    if (!List.of("primary", "co-parent", VIEWER).contains(role)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid parent role");
    }
  }

  /** A shareable accept link, the only email address it works for, and when it expires. */
  public record InvitationLink(String url, String email, Instant expiresAt) {
  }

  /** What an invitation link shows before sign-in. */
  public record InvitationPreview(
      String status,
      String familyName,
      String invitedBy,
      String role,
      String email,
      Instant expiresAt) {
  }

  /** A pending invitation to the caller's own address. */
  public record PendingInvitation(
      String id,
      String familyName,
      String invitedBy,
      String role,
      Instant expiresAt) {
  }

  /** Accepted invitation and the family now linked to the caller. */
  public record Acceptance(Invitation invitation, Family family) {
  }
}
