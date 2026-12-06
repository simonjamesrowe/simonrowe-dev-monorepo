package com.simonrowe.coparent.shared;

import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.FamilyViewerRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import java.util.Optional;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Central family-membership and permission policy for every CoParent use case.
 *
 * <p>Every check names a {@link FamilyPermission}; there is no "is a member" check to call. A
 * caller who is not a member of the family gets 404, so nothing reveals that it exists; a member
 * without the permission gets 403.
 */
@Component
public class CoparentAccessPolicy {

  public static final String ACTIVE = "active";
  /**
   * A co-parent who has been invited and not yet accepted. The row gives expenses, messages and
   * the calendar someone to name before they join; access checks never match it, because they
   * ask for ACTIVE.
   */
  public static final String INVITED = "invited";
  /** An invited co-parent whose invitation was cancelled. Kept so their expenses still resolve. */
  public static final String UNINVITED = "uninvited";
  public static final String PRIMARY = "primary";

  private final CoparentIdentity identity;
  private final ParentRepository parents;
  private final FamilyViewerRepository viewers;

  public CoparentAccessPolicy(
      final CoparentIdentity identity,
      final ParentRepository parents,
      final FamilyViewerRepository viewers) {
    this.identity = identity;
    this.parents = parents;
    this.viewers = viewers;
  }

  /**
   * The caller's membership of a family, holding {@code permission}.
   *
   * @throws ResponseStatusException 404 when the caller is not a member, 403 when the member
   *     lacks the permission
   */
  public FamilyMember require(final ObjectId familyId, final FamilyPermission permission) {
    final FamilyMember member = member(familyId)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Family not found"));
    if (!member.can(permission)) {
      throw forbidden();
    }
    return member;
  }

  /**
   * The caller's parent row in a family, holding {@code permission}. Writes use this, because
   * they record a parent as the actor; it refuses anyone who is not a parent with 403 even if
   * they were one day granted the permission.
   */
  public Parent requireParent(final ObjectId familyId, final FamilyPermission permission) {
    if (require(familyId, permission) instanceof FamilyMember.ParentMember parent) {
      return parent.parent();
    }
    throw forbidden();
  }

  /** The caller's membership of a family, if they have one: as a parent first, then a viewer. */
  public Optional<FamilyMember> member(final ObjectId familyId) {
    final String subject = identity.subject();
    final Optional<FamilyMember> parent = parents
        .findByFamilyIdAndAuth0IdAndStatus(familyId, subject, ACTIVE)
        .map(FamilyMember.ParentMember::new);
    if (parent.isPresent()) {
      return parent;
    }
    return viewers.findByFamilyIdAndAuth0IdAndStatus(familyId, subject, FamilyViewer.ACTIVE)
        .map(FamilyMember.ViewerMember::new);
  }

  /** Returns the caller identity accessor for services that need attribution. */
  public CoparentIdentity identity() {
    return identity;
  }

  private static ResponseStatusException forbidden() {
    return new ResponseStatusException(HttpStatus.FORBIDDEN,
        "You do not have access to this part of the family");
  }
}
