package com.simonrowe.coparent.shared;

import com.simonrowe.coparent.model.Child;
import com.simonrowe.coparent.model.Conversation;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.ConversationRepository;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Finds which family a request is about. Most CoParent routes carry {@code {familyId}}; the few
 * shaped around one resource ({@code /children/{childId}}, {@code /invitations/{invitationId}}
 * and so on) are resolved through the resource's own family.
 */
@Component
public class FamilyScopeResolver {

  /** The path variable that names the family directly. */
  public static final String FAMILY_ID = "familyId";

  private final Map<String, Function<ObjectId, Optional<ObjectId>>> resolvers;

  public FamilyScopeResolver(
      final ChildRepository children,
      final ParentRepository parents,
      final InvitationRepository invitations,
      final ConversationRepository conversations) {
    this.resolvers = Map.of(
        "childId", id -> children.findById(id).map(Child::familyId),
        "parentId", id -> parents.findById(id).map(Parent::familyId),
        "invitationId", id -> invitations.findById(id).map(Invitation::familyId),
        "conversationId", id -> conversations.findById(id).map(Conversation::familyId),
        "permissionId", id -> conversations.findByPermissionRequestIdAndDeletedAtIsNull(id)
            .map(Conversation::familyId));
  }

  /** The path variable names this resolver can find a family from. */
  public Set<String> resolvableVariables() {
    final java.util.HashSet<String> names = new java.util.HashSet<>(resolvers.keySet());
    names.add(FAMILY_ID);
    return Set.copyOf(names);
  }

  /**
   * The family a request's path variables point at.
   *
   * @throws ResponseStatusException 404 when the resource does not exist, 400 for a malformed
   *     id, and 500 when no variable can be resolved (which the startup check prevents)
   */
  public ObjectId resolve(final Map<String, String> pathVariables) {
    final String familyId = pathVariables.get(FAMILY_ID);
    if (familyId != null) {
      return CoparentIds.parse(familyId);
    }
    for (final Map.Entry<String, Function<ObjectId, Optional<ObjectId>>> resolver
        : resolvers.entrySet()) {
      final String value = pathVariables.get(resolver.getKey());
      if (value != null) {
        return resolver.getValue().apply(CoparentIds.parse(value))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found"));
      }
    }
    throw new IllegalStateException("No family can be found from " + pathVariables.keySet());
  }
}
