package com.simonrowe.brainwave;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Lets a grown-up play as one of their children without touching anything of the child's.
 *
 * <p>It copies the whole family under a family id nobody owns, and signs the grown-up in to the
 * copy. The game then needs almost no rules of its own for it: the league, the album and what
 * comes next all work as they do for the child, and nothing played can reach the real family. The
 * copy is thrown away when they finish, or after twelve hours.
 */
@Service
public class Trials {

  private static final String MARK = "try:";
  private static final Logger LOG = LoggerFactory.getLogger(Trials.class);

  private final MongoTemplate mongo;
  private final PlaySessions sessions;
  private final Clock clock;

  public Trials(final BrainwaveMongo mongo, final PlaySessions sessions, final Clock clock) {
    this.mongo = mongo.template();
    this.sessions = sessions;
    this.clock = clock;
  }

  /** Whether this is a copy rather than a real child. */
  static boolean is(final Child child) {
    return child.familyId().startsWith(MARK);
  }

  /** Every child who is not a copy. */
  static Query realChildren() {
    return Query.query(Criteria.where("familyId").not().regex("^" + MARK));
  }

  /**
   * Copies the family afresh and returns the token to play as this child.
   *
   * @param who the grown-up trying it, so two of them trying one child have a copy each
   */
  String start(final Child child, final String who) {
    final String family = MARK + child.id() + ":" + who;
    erase(family);
    final List<Child> children = mongo.find(
        Query.query(Criteria.where("familyId").is(child.familyId())), Child.class);
    // The children first, because the hourly tidy-up finds a copy by them.
    for (final Child each : children) {
      // No finishing time: a grown-up tries it once the children are in bed.
      mongo.insert(new Child(copyOf(family, each.id()), family, each.nickname(),
          each.mascot(), each.year(), each.pictureHash(), each.scanDay(), clock.instant(), null,
          each.topic()));
    }
    for (final Child each : children) {
      // Brothers and sisters are only there for the league.
      copyRecords(each.id(), copyOf(family, each.id()), family, each.id().equals(child.id())
          ? ChildRecords.BY_CHILD : List.of(PointsEntry.COLLECTION));
    }
    return sessions.addTrial(family, copyOf(family, child.id()));
  }

  private static String copyOf(final String family, final String childId) {
    return family + ":" + childId;
  }

  private void copyRecords(final String from, final String to, final String family,
      final List<String> collections) {
    for (final String collection : collections) {
      if (collection.equals(PlaySession.COLLECTION)) {
        continue;
      }
      final Criteria theirs = Criteria.where("childId").is(from);
      final List<Document> copies = new ArrayList<>(mongo.find(
          Query.query(collection.equals(Paper.COLLECTION)
              ? theirs.and("finishedAt").ne(null) : theirs), Document.class, collection));
      for (final Document copy : copies) {
        final String id = copy.getString("_id");
        copy.put("_id", id.contains(from) ? id.replace(from, to) : to + ":" + id);
        copy.put("childId", to);
        copy.put("familyId", family);
      }
      if (!copies.isEmpty()) {
        mongo.insert(copies, collection);
      }
    }
  }

  /** Throws away the copy being played, and says whether it was one. */
  boolean finish(final Player player) {
    final boolean trial = player.familyId().startsWith(MARK);
    if (trial) {
      erase(player.familyId());
    }
    return trial;
  }

  /** Throws away every copy that holds something about a family's children. */
  void endAll(final List<Child> children) {
    children.forEach(child -> eraseLike("^" + MARK + child.id() + "(:|$)"));
  }

  /** Throws away every copy one grown-up has open. */
  void endAllOf(final String who) {
    eraseLike("^" + MARK + ".*:" + who + "$");
  }

  private void eraseLike(final String pattern) {
    mongo.findDistinct(Query.query(Criteria.where("familyId").regex(pattern)), "familyId",
        Child.class, String.class).forEach(this::erase);
  }

  @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
  void sweep() {
    final Instant old = clock.instant().minus(PlaySessions.CHILD_LIFETIME);
    final List<String> families = mongo.findDistinct(Query.query(Criteria.where("familyId")
        .regex("^" + MARK).and("createdAt").lt(Date.from(old))), "familyId", Child.class,
        String.class);
    families.forEach(this::erase);
    if (!families.isEmpty()) {
      LOG.info("Threw away {} finished tries of the children's game", families.size());
    }
  }

  private void erase(final String family) {
    final Query theirs = Query.query(Criteria.where("familyId").is(family));
    final List<String> copies = mongo.find(theirs, Child.class).stream().map(Child::id).toList();
    // By family as well as by child, so a copy left half made by a crash goes too.
    ChildRecords.BY_CHILD.forEach(collection -> mongo.remove(theirs, collection));
    copies.forEach(copy -> ChildRecords.erase(mongo, copy));
  }
}
