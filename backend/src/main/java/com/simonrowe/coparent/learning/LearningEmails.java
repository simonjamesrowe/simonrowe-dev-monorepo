package com.simonrowe.coparent.learning;

import com.simonrowe.brainwave.LearningReports;
import com.simonrowe.brainwave.LearningReports.Week;
import com.simonrowe.coparent.config.CoparentProperties;
import com.simonrowe.coparent.learning.LearningMailer.Recipient;
import com.simonrowe.coparent.learning.LearningMailer.Report;
import com.simonrowe.coparent.model.Child;
import com.simonrowe.coparent.model.Family;
import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.LearningEmail;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.FamilyRepository;
import com.simonrowe.coparent.persistence.FamilyViewerRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.FamilyMember;
import com.simonrowe.coparent.shared.FamilyPermission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Emails everyone who can see a linked child how the week went, at six on Sunday evening. It
 * tries again each hour until nine for anyone it did not reach. A family whose children played
 * nothing all week is sent nothing.
 */
@Component
public class LearningEmails {

  private static final ZoneId LONDON = ZoneId.of("Europe/London");
  private static final Logger LOG = LoggerFactory.getLogger(LearningEmails.class);

  private final LearningReports reports;
  private final ChildRepository children;
  private final FamilyRepository families;
  private final ParentRepository parents;
  private final FamilyViewerRepository viewers;
  private final LearningMailer mailer;
  private final CoparentProperties properties;
  private final MongoTemplate mongo;
  private final Clock clock;

  public LearningEmails(final LearningReports reports, final ChildRepository children,
      final FamilyRepository families, final ParentRepository parents,
      final FamilyViewerRepository viewers, final LearningMailer mailer,
      final CoparentProperties properties,
      @Qualifier("coparentMongoTemplate") final MongoTemplate mongo, final Clock clock) {
    this.reports = reports;
    this.children = children;
    this.families = families;
    this.parents = parents;
    this.viewers = viewers;
    this.mailer = mailer;
    this.properties = properties;
    this.mongo = mongo;
    this.clock = clock;
  }

  @Scheduled(cron = "${coparent.learning.email-cron:0 0 18-21 * * SUN}", zone = "Europe/London")
  void send() {
    if (!properties.enabled() || !properties.emailEnabled()) {
      return;
    }
    final String today = LocalDate.now(clock.withZone(LONDON)).toString();
    final List<ObjectId> linked = reports.linked().stream().map(ObjectId::new).toList();
    final Map<ObjectId, List<Child>> byFamily = children.findAllById(linked).stream()
        .filter(child -> child.deletedAt() == null)
        .collect(Collectors.groupingBy(Child::familyId));
    for (final Family family : families.findByIdInAndDeletedAtIsNull(byFamily.keySet())) {
      try {
        send(family.id(), byFamily.get(family.id()), today);
      } catch (RuntimeException failure) {
        LOG.warn("A family's weekly learning emails stopped part way", failure);
      }
    }
  }

  private void send(final ObjectId familyId, final List<Child> linked, final String today) {
    final Map<String, Week> weeks =
        reports.weeks(linked.stream().map(child -> child.id().toHexString()).toList());
    final List<Report> report = linked.stream()
        .sorted(Comparator.comparing(Child::createdAt))
        .filter(child -> weeks.containsKey(child.id().toHexString()))
        .map(child -> new Report(firstName(child.fullName()),
            weeks.get(child.id().toHexString()))).toList();
    if (report.stream().noneMatch(each -> each.week().played())) {
      return;
    }
    recipients(familyId).filter(to -> claim(to, familyId, today)).forEach(to -> {
      if (!mailer.week(to, report)) {
        // Forgotten, so that the next hour tries again.
        mongo.updateFirst(byId(to.id()), new Update().unset("lastWeek"), LearningEmail.class);
      }
    });
  }

  private Stream<Recipient> recipients(final ObjectId familyId) {
    return Stream.concat(
        parents.findByFamilyIdAndStatus(familyId, CoparentAccessPolicy.ACTIVE).stream()
            .filter(parent -> new FamilyMember.ParentMember(parent).can(FamilyPermission.LEARNING))
            .map(parent -> new Recipient(parent.id(), parent.fullName(), parent.email())),
        viewers.findByFamilyIdAndStatusInOrderByCreatedAtAsc(familyId,
            List.of(FamilyViewer.ACTIVE)).stream()
            .filter(viewer -> new FamilyMember.ViewerMember(viewer).can(FamilyPermission.LEARNING))
            .map(viewer -> new Recipient(viewer.id(), viewer.fullName(), viewer.email())))
        .filter(to -> to.email() != null && !to.email().isBlank());
  }

  /** Marks this week's as sent before it is, so that a restart cannot send it twice. */
  private boolean claim(final Recipient to, final ObjectId familyId, final String today) {
    try {
      mongo.upsert(byId(to.id()).addCriteria(Criteria.where("off").ne(true)
          .and("lastWeek").ne(today)), new Update().set("lastWeek", today)
          .setOnInsert("familyId", familyId).setOnInsert("off", false), LearningEmail.class);
      return true;
    } catch (DuplicateKeyException sentOrTurnedOff) {
      return false;
    }
  }

  private static Query byId(final ObjectId id) {
    return Query.query(Criteria.where("_id").is(id));
  }

  static String firstName(final String fullName) {
    return fullName == null ? "" : fullName.strip().split("\\s", 2)[0];
  }
}
