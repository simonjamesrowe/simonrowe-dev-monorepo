package com.simonrowe.coparent.learning;

import com.simonrowe.brainwave.LearningReports;
import com.simonrowe.brainwave.LearningReports.Detail;
import com.simonrowe.brainwave.LearningReports.Week;
import com.simonrowe.brainwave.Praises.SentPraise;
import com.simonrowe.coparent.model.Child;
import com.simonrowe.coparent.model.LearningEmail;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.CoparentIdentity;
import com.simonrowe.coparent.shared.FamilyMember;
import com.simonrowe.coparent.shared.FamilyPermission;
import java.util.List;
import java.util.Map;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Shows a family how its linked children are getting on. The game is only ever asked about
 * children who are in the caller's own family and have not been removed from it.
 */
@Service
public class LearningService {

  private final CoparentAccessPolicy access;
  private final ChildRepository children;
  private final LearningReports reports;
  private final MongoTemplate mongo;

  public LearningService(final CoparentAccessPolicy access, final ChildRepository children,
      final LearningReports reports,
      @Qualifier("coparentMongoTemplate") final MongoTemplate mongo) {
    this.access = access;
    this.children = children;
    this.reports = reports;
    this.mongo = mongo;
  }

  /** One linked child's week. */
  public record ChildWeek(String childId, Week week) {
  }

  /**
   * The family's linked children.
   *
   * @param gameUrl the game's own pages for grown-ups, or null when the caller cannot open them
   * @param weeklyEmail whether the caller gets the weekly email
   */
  public record LearningView(List<ChildWeek> children, String gameUrl, boolean weeklyEmail) {
  }

  LearningView week(final ObjectId familyId) {
    final FamilyMember member = access.require(familyId, FamilyPermission.LEARNING);
    final List<String> ids = children.findByFamilyIdAndDeletedAtIsNull(familyId).stream()
        .map(Child::id).map(ObjectId::toHexString).toList();
    final Map<String, Week> weeks = reports.weeks(ids);
    final CoparentIdentity caller = access.identity();
    final LearningEmail email = mongo.findById(member.id(), LearningEmail.class);
    return new LearningView(ids.stream().filter(weeks::containsKey)
        .map(id -> new ChildWeek(id, weeks.get(id))).toList(),
        reports.pagesFor(ids, caller.subject(), caller.emailOrNull()).orElse(null),
        email == null || !email.off());
  }

  Detail detail(final ObjectId familyId, final ObjectId childId) {
    return reports.detail(child(familyId, childId)).orElseThrow(LearningService::notLinked);
  }

  List<SentPraise> praise(final ObjectId familyId, final ObjectId childId) {
    return reports.praise(child(familyId, childId)).orElseThrow(LearningService::notLinked);
  }

  List<SentPraise> praise(final ObjectId familyId, final ObjectId childId, final String text,
      final String signed) {
    return reports.praise(child(familyId, childId), text, signed)
        .orElseThrow(LearningService::notLinked);
  }

  LearningView email(final ObjectId familyId, final boolean on) {
    final FamilyMember member = access.require(familyId, FamilyPermission.LEARNING);
    mongo.upsert(Query.query(Criteria.where("_id").is(member.id())),
        new Update().set("off", !on).setOnInsert("familyId", familyId), LearningEmail.class);
    return week(familyId);
  }

  /** The child's id, once the caller may see how they are getting on. */
  private String child(final ObjectId familyId, final ObjectId childId) {
    access.require(familyId, FamilyPermission.LEARNING);
    return children.findByIdAndFamilyIdAndDeletedAtIsNull(childId, familyId)
        .map(child -> child.id().toHexString()).orElseThrow(LearningService::notLinked);
  }

  private static ResponseStatusException notLinked() {
    return new ResponseStatusException(HttpStatus.NOT_FOUND,
        "This child is not linked to the learning game");
  }
}
