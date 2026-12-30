package com.simonrowe.brainwave;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/**
 * The only way a child signs in. A grown-up, signed in with Auth0, sets a laptop up; it is given
 * a token that can list the family's children and nothing else, and a child then picks themselves
 * and their secret pictures for a token that can only play. Neither works anywhere else on the
 * site, and removing the laptop ends both.
 */
@Service
public class PlaySessions {

  static final Duration DEVICE_LIFETIME = Duration.ofDays(365);
  static final Duration CHILD_LIFETIME = Duration.ofHours(12);
  private static final int TOKEN_BYTES = 32;

  private final MongoTemplate mongo;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  public PlaySessions(final BrainwaveMongo mongo, final Clock clock) {
    this.mongo = mongo.template();
    this.clock = clock;
  }

  /** Sets up a laptop and returns its token, which is never shown again. */
  String addDevice(final String familyId, final String label) {
    final String id = UUID.randomUUID().toString();
    return save(id, familyId, null, null, label, DEVICE_LIFETIME);
  }

  /** Signs a child in on a laptop. */
  String addChild(final Player device, final String childId) {
    return save(UUID.randomUUID().toString(), device.familyId(), childId, device.deviceId(), null,
        CHILD_LIFETIME);
  }

  /** Signs a grown-up in to a copy made by {@link Trials}, on no laptop in particular. */
  String addTrial(final String familyId, final String childId) {
    return save(UUID.randomUUID().toString(), familyId, childId, null, null, CHILD_LIFETIME);
  }

  private String save(final String id, final String familyId, final String childId,
      final String deviceId, final String label, final Duration lifetime) {
    final byte[] bytes = new byte[TOKEN_BYTES];
    random.nextBytes(bytes);
    final String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    final Instant now = clock.instant();
    mongo.insert(new PlaySession(ClipStore.sha256(token), id, familyId, childId, deviceId, label,
        now, now.plus(lifetime)));
    return token;
  }

  /** Whose token this is, or empty when it is unknown, ended or out of date. */
  Optional<Player> find(final String token) {
    final PlaySession session = mongo.findById(ClipStore.sha256(token), PlaySession.class);
    if (session == null || !session.expiresAt().isAfter(clock.instant())) {
      return Optional.empty();
    }
    return Optional.of(new Player(session.sessionId(), session.familyId(), session.childId(),
        session.childId() == null ? session.sessionId() : session.deviceId()));
  }

  List<PlaySession> devices(final String familyId) {
    return mongo.find(Query.query(Criteria.where("familyId").is(familyId).and("childId").is(null))
        .with(Sort.by("createdAt")), PlaySession.class);
  }

  /** Forgets a laptop and signs out whoever is playing on it. */
  void removeDevice(final String familyId, final String deviceId) {
    mongo.remove(Query.query(Criteria.where("familyId").is(familyId).orOperator(
        Criteria.where("sessionId").is(deviceId), Criteria.where("deviceId").is(deviceId))),
        PlaySession.class);
  }

  void signOut(final Player player) {
    mongo.remove(Query.query(Criteria.where("sessionId").is(player.sessionId())),
        PlaySession.class);
  }
}
