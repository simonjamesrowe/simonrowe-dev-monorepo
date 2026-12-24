package com.simonrowe.chat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.compaction.CompactionResult;
import org.springframework.ai.session.compaction.CompactionStrategy;
import org.springframework.ai.session.compaction.CompactionTrigger;

/**
 * Spring AI's in-memory chat sessions, with a limit on how much they can hold.
 *
 * <p>{@code InMemorySessionRepository} is a map that nothing removes from on its own. Both chats
 * are open to anyone and take the session id from the browser, so a client that varies the id
 * adds an entry per request. A scheduled sweep does not close that, because a burst between two
 * sweeps is still unlimited. So the limits are applied here, as sessions are used:
 *
 * <ul>
 *   <li><b>A cap on sessions</b>, dropping the least recently used. That visitor's next question
 *       starts a new conversation, which is a much better failure than running out of heap.</li>
 *   <li><b>An idle time</b>, counted from the last use. The library's own expiry is fixed when a
 *       session is created, so it would end a conversation that is still going, and it is
 *       neither checked on read nor swept. It is not used here.</li>
 *   <li><b>Compaction really deletes.</b> The library keeps every event it compacts away, for a
 *       recall tool neither chat offers, so a long conversation would hold every tool result it
 *       ever had (up to 12,000 characters each for Term Time).</li>
 * </ul>
 *
 * <p>Writing to a session that is no longer held is ignored rather than refused. The library
 * writes the answer after the visitor has already read it, and an exception at that point adds
 * "Something went wrong" to the end of a complete answer.
 *
 * <p>This wraps the service rather than the repository because the repository's contract says an
 * append to an unknown session must throw.
 */
public class BoundedSessionService implements SessionService {

  private static final Logger LOG = LoggerFactory.getLogger(BoundedSessionService.class);

  private final int maxSessions;
  private final Duration idleTimeout;
  private final Clock clock;
  private final InMemorySessionRepository repository = InMemorySessionRepository.builder().build();
  private final SessionService delegate =
      DefaultSessionService.builder().sessionRepository(repository).build();

  /**
   * When each session was last used, least recently used first. Every method holds this object's
   * lock, which keeps this map and the repository in step; a chat turn makes a handful of short
   * in-memory calls, so contention does not matter.
   */
  private final Map<String, Instant> lastUsed = new LinkedHashMap<>(16, 0.75f, true);

  /**
   * Creates an empty store.
   *
   * @param maxSessions the most sessions to hold at once
   * @param idleTimeout how long a session survives without being used
   * @param clock the clock idleness is measured against
   */
  public BoundedSessionService(
      final int maxSessions, final Duration idleTimeout, final Clock clock) {
    this.maxSessions = Math.max(1, maxSessions);
    this.idleTimeout = idleTimeout;
    this.clock = clock;
  }

  @Override
  public synchronized Session create(final CreateSessionRequest request) {
    deleteExpiredSessions(clock.instant());
    final Session session = delegate.create(request);
    lastUsed.put(session.id(), clock.instant());
    while (lastUsed.size() > maxSessions) {
      delete(lastUsed.keySet().iterator().next());
    }
    return session;
  }

  @Override
  public synchronized Session findById(final String sessionId) {
    return use(sessionId) ? delegate.findById(sessionId) : null;
  }

  @Override
  public synchronized List<Session> findByMetadata(final String name, final String value) {
    deleteExpiredSessions(clock.instant());
    return delegate.findByMetadata(name, value);
  }

  @Override
  public synchronized void delete(final String sessionId) {
    lastUsed.remove(sessionId);
    delegate.delete(sessionId);
  }

  /** Deletes the sessions whose idle time had run out before the given instant. */
  @Override
  public synchronized int deleteExpiredSessions(final Instant before) {
    final List<String> expired = lastUsed.entrySet().stream()
        .filter(entry -> entry.getValue().plus(idleTimeout).isBefore(before))
        .map(Map.Entry::getKey)
        .toList();
    expired.forEach(this::delete);
    return expired.size();
  }

  @Override
  public synchronized void appendEvent(final SessionEvent event) {
    if (use(event.getSessionId())) {
      delegate.appendEvent(event);
    } else {
      LOG.debug("Not storing a message for session {}: it is no longer held",
          event.getSessionId());
    }
  }

  @Override
  public synchronized boolean appendEvents(
      final String sessionId, final List<SessionEvent> events, final long expectedVersion) {
    return use(sessionId) && delegate.appendEvents(sessionId, events, expectedVersion);
  }

  @Override
  public synchronized long getEventVersion(final String sessionId) {
    return use(sessionId) ? delegate.getEventVersion(sessionId) : 0;
  }

  @Override
  public synchronized List<SessionEvent> getEvents(
      final String sessionId, final EventFilter filter) {
    return use(sessionId) ? delegate.getEvents(sessionId, filter) : List.of();
  }

  @Override
  public synchronized CompactionResult compact(final String sessionId,
      final CompactionTrigger trigger, final CompactionStrategy strategy) {
    final Session session = findById(sessionId);
    if (session == null) {
      return CompactionResult.unchanged();
    }
    final CompactionResult result = delegate.compact(sessionId, trigger, strategy);
    if (!result.isUnchanged()) {
      // Rewrites the log as only what the next prompt will read; see the class comment.
      final List<SessionEvent> kept = delegate.getEvents(sessionId, EventFilter.active());
      repository.delete(sessionId);
      repository.save(session);
      if (!kept.isEmpty()) {
        repository.appendEvents(sessionId, kept, 0);
      }
    }
    return result;
  }

  /**
   * How many sessions are held, including any that have expired but not been swept yet.
   *
   * @return the session count
   */
  synchronized int size() {
    return lastUsed.size();
  }

  /** Whether the session is still held. Counts as a use when it is, and deletes it if idle. */
  private boolean use(final String sessionId) {
    final Instant used = lastUsed.get(sessionId);
    if (used == null) {
      return false;
    }
    final Instant now = clock.instant();
    if (used.plus(idleTimeout).isBefore(now)) {
      delete(sessionId);
      return false;
    }
    lastUsed.put(sessionId, now);
    return true;
  }
}
