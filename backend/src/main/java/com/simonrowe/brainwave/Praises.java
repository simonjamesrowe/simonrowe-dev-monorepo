package com.simonrowe.brainwave;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Grown-ups telling a child well done, from the game or from CoParent. The child's page asks for
 * them every few seconds, so one arrives while they play; that needs no connection to be held
 * open and nothing to reconnect.
 */
@Service
public class Praises {

  private static final int MAX_TEXT = 140;
  private static final int MAX_WAITING = 10;
  private static final int SHOWN = 5;

  private final MongoTemplate mongo;
  private final Clock clock;

  public Praises(final BrainwaveMongo mongo, final Clock clock) {
    this.mongo = mongo.template();
    this.clock = clock;
  }

  /**
   * What a grown-up sent.
   *
   * @param seenOn the day the child saw it, or null while it is waiting
   */
  public record SentPraise(String text, String signed, String seenOn) {
  }

  /** What a child is shown. */
  public record WaitingPraise(String id, String text, String signed) {
  }

  /** The last few, from every grown-up, newest first. */
  List<SentPraise> sent(final Child child) {
    return mongo.find(Query.query(Criteria.where("childId").is(child.id()))
        .with(Sort.by(Sort.Direction.DESC, "sentAt")).limit(SHOWN), Praise.class).stream()
        .map(praise -> new SentPraise(praise.text(), praise.signed(), praise.seenAt() == null
            ? null : praise.seenAt().atZone(SchoolDay.LONDON).toLocalDate().toString())).toList();
  }

  List<SentPraise> send(final Child child, final String message, final String from) {
    final String text = message == null ? "" : message.strip();
    if (text.isEmpty() || text.length() > MAX_TEXT) {
      throw BrainwaveFamilyService.bad("Write up to " + MAX_TEXT + " letters");
    }
    final String signed = Helpers.name(from);
    if (mongo.count(unseen(child.id()), Praise.class) >= MAX_WAITING) {
      throw new ResponseStatusException(HttpStatus.CONFLICT,
          "%s has %d waiting already. Let them see those first."
              .formatted(child.nickname(), MAX_WAITING));
    }
    mongo.insert(new Praise(UUID.randomUUID().toString(), child.id(), signed, text,
        clock.instant(), null));
    return sent(child);
  }

  /** What a child has not seen yet, oldest first. */
  List<WaitingPraise> waiting(final String childId) {
    return mongo.find(unseen(childId).with(Sort.by("sentAt")), Praise.class).stream()
        .map(praise -> new WaitingPraise(praise.id(), praise.text(), praise.signed())).toList();
  }

  void seen(final String childId, final String id) {
    mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("childId").is(childId)
        .and("seenAt").is(null)), new Update().set("seenAt", clock.instant()), Praise.class);
  }

  private static Query unseen(final String childId) {
    return Query.query(Criteria.where("childId").is(childId).and("seenAt").is(null));
  }
}
