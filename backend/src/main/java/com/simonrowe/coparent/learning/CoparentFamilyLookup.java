package com.simonrowe.coparent.learning;

import com.simonrowe.brainwave.CoparentFamily;
import com.simonrowe.coparent.config.CoparentProperties;
import com.simonrowe.coparent.model.Child;
import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Tells the learning game which children its owner is a parent of, and who else is in the
 * family. The game asks with the owner's own verified sign-in, outside the passkey lock, so it
 * is given names, and the addresses the owner would otherwise type, and nothing else.
 */
@Component
public class CoparentFamilyLookup implements CoparentFamily {

  private final MongoTemplate mongo;
  private final CoparentProperties properties;

  public CoparentFamilyLookup(@Qualifier("coparentMongoTemplate") final MongoTemplate mongo,
      final CoparentProperties properties) {
    this.mongo = mongo;
    this.properties = properties;
  }

  @Override
  public List<Choice> parentedBy(final String subject, final String email) {
    return mongo.find(in(families(parents(subject, email))).with(Sort.by("createdAt"))
            .addCriteria(Criteria.where("deletedAt").is(null)), Child.class).stream()
        .map(child -> new Choice(child.id().toHexString(), child.fullName())).toList();
  }

  @Override
  public List<Person> peopleWith(final String subject, final String email) {
    final List<Parent> them = parents(subject, email);
    final Set<ObjectId> themselves = them.stream().map(Parent::id).collect(Collectors.toSet());
    final Query joined = in(families(them)).with(Sort.by("createdAt"))
        .addCriteria(Criteria.where("status").is(CoparentAccessPolicy.ACTIVE));
    return Stream.concat(
        mongo.find(joined, Parent.class).stream()
            .filter(parent -> !themselves.contains(parent.id()))
            .map(parent -> new Person(parent.fullName(), parent.email())),
        mongo.find(joined, FamilyViewer.class).stream()
            .map(viewer -> new Person(viewer.fullName(), viewer.email())))
        .filter(person -> person.email() != null).distinct().toList();
  }

  /** The families somebody is a parent in, once each. */
  private static List<ObjectId> families(final List<Parent> parents) {
    return parents.stream().map(Parent::familyId).filter(Objects::nonNull).distinct().toList();
  }

  private static Query in(final List<ObjectId> families) {
    return Query.query(Criteria.where("familyId").in(families));
  }

  private List<Parent> parents(final String subject, final String email) {
    if (!properties.enabled()) {
      return List.of();
    }
    final Criteria them = Criteria.where("status").is(CoparentAccessPolicy.ACTIVE);
    // Google and a password are two accounts to Auth0, but one verified address is one person.
    return mongo.find(Query.query(email == null ? them.and("auth0Id").is(subject)
        : them.orOperator(Criteria.where("auth0Id").is(subject),
            Criteria.where("email").is(email.toLowerCase(Locale.ROOT)))), Parent.class);
  }
}
