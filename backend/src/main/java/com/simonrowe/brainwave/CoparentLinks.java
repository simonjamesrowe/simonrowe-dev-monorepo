package com.simonrowe.brainwave;

import com.simonrowe.brainwave.CoparentFamily.Choice;
import com.simonrowe.brainwave.CoparentFamily.Person;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Which child in CoParent each child here is. From then on everyone who can see that child in
 * CoParent sees how they are getting on, until the owner unlinks them.
 */
@Service
public class CoparentLinks {

  private final MongoTemplate mongo;
  private final BrainwaveFamilyService families;
  private final CoparentFamily coparent;

  public CoparentLinks(final BrainwaveMongo mongo, final BrainwaveFamilyService families,
      final CoparentFamily coparent) {
    this.mongo = mongo.template();
    this.families = families;
    this.coparent = coparent;
  }

  /** One linked child. */
  public record Link(String childId, String coparentChildId) {
  }

  /**
   * The owner's children in CoParent, and which are linked.
   *
   * @param people everybody else in the family, to suggest as helpers
   */
  public record Links(List<Choice> choices, List<Link> links, List<Person> people) {
  }

  Links of(final String familyId) {
    final Family family = mongo.findById(familyId, Family.class);
    return new Links(choices(familyId), families.childrenOf(familyId).stream()
        .filter(child -> child.coparentChildId() != null)
        .map(child -> new Link(child.id(), child.coparentChildId())).toList(),
        coparent.peopleWith(family.ownerSubject(), family.ownerEmail()));
  }

  /**
   * Links a child, or unlinks them.
   *
   * @param coparentChildId one of the owner's own children in CoParent, or null to unlink
   */
  Links link(final String familyId, final String childId, final String coparentChildId) {
    final Child child = families.child(familyId, childId);
    if (coparentChildId != null && choices(familyId).stream()
        .noneMatch(choice -> choice.id().equals(coparentChildId))) {
      throw BrainwaveFamilyService.bad("That isn’t one of your children in CoParent");
    }
    try {
      mongo.updateFirst(WordLibrary.byId(child.id()), coparentChildId == null
          ? new Update().unset("coparentChildId")
          : new Update().set("coparentChildId", coparentChildId), Child.class);
    } catch (DuplicateKeyException taken) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "Another child is already linked to them. Unlink that one first.", taken);
    }
    return of(familyId);
  }

  private List<Choice> choices(final String familyId) {
    final Family family = mongo.findById(familyId, Family.class);
    return coparent.parentedBy(family.ownerSubject(), family.ownerEmail());
  }
}
