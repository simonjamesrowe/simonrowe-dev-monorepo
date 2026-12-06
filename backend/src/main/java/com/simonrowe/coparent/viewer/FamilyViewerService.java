package com.simonrowe.coparent.viewer;

import com.simonrowe.coparent.invitation.InvitedParents;
import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.CoparentAuditService;
import com.simonrowe.coparent.persistence.FamilyViewerRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.FamilyMember;
import com.simonrowe.coparent.shared.FamilyPermission;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Family viewers: someone outside the couple, such as a grandparent, who can see the family
 * but change nothing. Either parent manages them; the invitation itself goes through
 * {@code InvitationService}, which calls {@link #reserve} and {@link #adopt}.
 */
@Service
public class FamilyViewerService {

  public static final int MAX_RELATIONSHIP = 40;

  private static final String INVITATION_PENDING = "pending";

  private final FamilyViewerRepository viewers;
  private final ParentRepository parents;
  private final CoparentAccessPolicy access;
  private final CoparentAuditService audits;
  private final ViewerMailer mailer;
  private final MongoTemplate mongoTemplate;
  private final Clock clock;

  @Autowired
  public FamilyViewerService(
      final FamilyViewerRepository viewers,
      final ParentRepository parents,
      final CoparentAccessPolicy access,
      final CoparentAuditService audits,
      final ViewerMailer mailer,
      @Qualifier("coparentMongoTemplate") final MongoTemplate mongoTemplate) {
    this(viewers, parents, access, audits, mailer, mongoTemplate, Clock.systemUTC());
  }

  FamilyViewerService(
      final FamilyViewerRepository viewers,
      final ParentRepository parents,
      final CoparentAccessPolicy access,
      final CoparentAuditService audits,
      final ViewerMailer mailer,
      final MongoTemplate mongoTemplate,
      final Clock clock) {
    this.viewers = viewers;
    this.parents = parents;
    this.access = access;
    this.audits = audits;
    this.mailer = mailer;
    this.mongoTemplate = mongoTemplate;
    this.clock = clock;
  }

  /** The family's invited and active viewers, oldest first. */
  public List<FamilyViewer> list(final ObjectId familyId) {
    access.requireParent(familyId, FamilyPermission.VIEWERS_MANAGE);
    return viewers.findByFamilyIdAndStatusInOrderByCreatedAtAsc(familyId,
        List.of(FamilyViewer.INVITED, FamilyViewer.ACTIVE));
  }

  /**
   * Reserves, or re-reserves, the viewer row for an invitation, with the grants it was sent
   * with. One row per family and email: inviting a removed viewer again reuses theirs.
   *
   * @throws ResponseStatusException 400 when this email already views the family
   */
  public FamilyViewer reserve(final Parent inviter, final String email, final String name,
      final String relationship, final FamilyViewer.Grants grants) {
    final ObjectId familyId = inviter.familyId();
    final String cleanRelationship = relationship(relationship);
    viewers.findByFamilyIdAndEmail(familyId, email)
        .filter(existing -> FamilyViewer.ACTIVE.equals(existing.status()))
        .ifPresent(existing -> {
          throw badRequest("This person can already view the family");
        });
    final Instant now = clock.instant();
    final Query query = Query.query(Criteria.where("familyId").is(familyId).and("email").is(email)
        .and("status").ne(FamilyViewer.ACTIVE));
    final Update update = new Update()
        .set("status", FamilyViewer.INVITED)
        .set("fullName", name == null || name.isBlank()
            ? InvitedParents.nameFromEmail(email) : name.strip())
        .set("relationship", cleanRelationship)
        .set("grants", grants == null ? FamilyViewer.Grants.NONE : grants)
        .set("invitedBy", inviter.id())
        .unset("auth0Id").unset("acceptedAt").unset("removedAt").unset("removedBy")
        .set("updatedAt", now)
        .setOnInsert("createdAt", now);
    try {
      mongoTemplate.upsert(query, update, FamilyViewer.class);
    } catch (DuplicateKeyException raced) {
      // Either a concurrent invite inserted the row first, or the row became active between the
      // check and the write; the unique (familyId, email) index keeps one row either way.
      throw badRequest("This person can already view the family, or is being invited now");
    }
    final FamilyViewer saved = viewers.findByFamilyIdAndEmail(familyId, email).orElseThrow();
    audits.record(familyId, "viewer", saved.id(), "invite", grantsAudit(saved.grants()));
    return saved;
  }

  /** The other active parents learn who was invited. Nobody, before the co-parent joins. */
  public void notifyOtherParents(final Parent inviter, final FamilyViewer viewer) {
    parents.findByFamilyIdAndStatus(inviter.familyId(), CoparentAccessPolicy.ACTIVE).stream()
        .filter(parent -> !parent.id().equals(inviter.id()))
        .forEach(parent -> mailer.invited(parent, inviter, viewer));
  }

  /** Re-opens a viewer row for a resent invitation, keeping the grants it already had. */
  public void reopen(final ObjectId familyId, final String email) {
    final Instant now = clock.instant();
    mongoTemplate.updateFirst(Query.query(Criteria.where("familyId").is(familyId)
            .and("email").is(email).and("status").is(FamilyViewer.REMOVED)),
        new Update().set("status", FamilyViewer.INVITED).unset("auth0Id").unset("removedAt")
            .unset("removedBy").set("updatedAt", now), FamilyViewer.class);
  }

  /** Marks an invited viewer removed when their invitation is cancelled. */
  public void retire(final ObjectId familyId, final String email) {
    final Instant now = clock.instant();
    mongoTemplate.updateFirst(Query.query(Criteria.where("familyId").is(familyId)
            .and("email").is(email).and("status").is(FamilyViewer.INVITED)),
        new Update().set("status", FamilyViewer.REMOVED).set("removedAt", now)
            .set("updatedAt", now), FamilyViewer.class);
  }

  /**
   * Turns the reserved row into the caller's membership. Idempotent for the same person.
   *
   * @throws ResponseStatusException 400 when the invitation's viewer was removed meanwhile
   */
  public FamilyViewer adopt(final Invitation invitation, final String subject,
      final String name) {
    final Instant now = clock.instant();
    final Update update = new Update().set("status", FamilyViewer.ACTIVE)
        .set("auth0Id", subject).set("acceptedAt", now).set("updatedAt", now);
    if (name != null && !name.isBlank()) {
      update.set("fullName", name.strip());
    }
    mongoTemplate.updateFirst(Query.query(Criteria.where("familyId").is(invitation.familyId())
        .and("email").is(invitation.email()).and("status").is(FamilyViewer.INVITED)),
        update, FamilyViewer.class);
    final FamilyViewer viewer = viewers.findByFamilyIdAndEmail(invitation.familyId(),
        invitation.email()).orElse(null);
    if (viewer == null || !FamilyViewer.ACTIVE.equals(viewer.status())
        || !subject.equals(viewer.auth0Id())) {
      throw badRequest("This invitation is no longer valid");
    }
    return viewer;
  }

  /** Changes a viewer's relationship or grants. A null value leaves it as it is. */
  public FamilyViewer update(final ObjectId familyId, final ObjectId viewerId,
      final String relationship, final boolean relationshipGiven,
      final FamilyViewer.Grants grants) {
    access.requireParent(familyId, FamilyPermission.VIEWERS_MANAGE);
    final FamilyViewer current = requireLive(familyId, viewerId);
    final Update update = new Update().set("updatedAt", clock.instant());
    if (relationshipGiven) {
      update.set("relationship", relationship(relationship));
    }
    if (grants != null) {
      update.set("grants", grants);
    }
    mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(current.id())), update,
        FamilyViewer.class);
    final FamilyViewer saved = viewers.findById(current.id()).orElseThrow();
    audits.record(familyId, "viewer", saved.id(), "update", grantsAudit(saved.grants()));
    return saved;
  }

  /**
   * Removes a viewer, taking effect on their next request. An invited viewer's pending
   * invitation is cancelled with them, so its link stops working.
   */
  public void remove(final ObjectId familyId, final ObjectId viewerId) {
    final Parent actor = access.requireParent(familyId, FamilyPermission.VIEWERS_MANAGE);
    final FamilyViewer current = requireLive(familyId, viewerId);
    markRemoved(current, actor.id());
    audits.record(familyId, "viewer", current.id(), "remove", Map.of());
  }

  /** The caller stops viewing a family. */
  public void leave(final ObjectId familyId) {
    final FamilyMember member = access.require(familyId, FamilyPermission.FAMILY_LEAVE);
    if (!(member instanceof FamilyMember.ViewerMember viewer)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a viewer can leave");
    }
    markRemoved(viewer.viewer(), viewer.viewer().id());
    audits.record(familyId, "viewer", viewer.viewer().id(), "leave", Map.of());
  }

  private void markRemoved(final FamilyViewer viewer, final ObjectId removedBy) {
    final Instant now = clock.instant();
    mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(viewer.id())),
        new Update().set("status", FamilyViewer.REMOVED).set("removedAt", now)
            .set("removedBy", removedBy).set("updatedAt", now), FamilyViewer.class);
    mongoTemplate.updateMulti(Query.query(Criteria.where("familyId").is(viewer.familyId())
            .and("email").is(viewer.email()).and("role").is("viewer")
            .and("status").is(INVITATION_PENDING)),
        new Update().set("status", "canceled").set("canceledAt", now).set("updatedAt", now),
        Invitation.class);
  }

  private FamilyViewer requireLive(final ObjectId familyId, final ObjectId viewerId) {
    return viewers.findByIdAndFamilyId(viewerId, familyId)
        .filter(viewer -> !FamilyViewer.REMOVED.equals(viewer.status()))
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
            "Viewer not found"));
  }

  private static String relationship(final String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    final String clean = value.strip();
    if (clean.length() > MAX_RELATIONSHIP) {
      throw badRequest("Keep the relationship to %d characters".formatted(MAX_RELATIONSHIP));
    }
    return clean;
  }

  // Never the viewer's email or name: they are someone outside the family's own records.
  private static Map<String, Object> grantsAudit(final FamilyViewer.Grants grants) {
    return Map.of("medicalNotes", grants.medicalNotes(),
        "sharedDocuments", grants.sharedDocuments());
  }

  private static ResponseStatusException badRequest(final String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
