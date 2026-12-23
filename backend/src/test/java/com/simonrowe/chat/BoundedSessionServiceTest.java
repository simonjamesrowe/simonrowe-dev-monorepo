package com.simonrowe.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.SessionEvent;

/**
 * The limits on what the chats remember.
 *
 * <p>Both chats are open to anyone and the session id comes from the browser, so a client that
 * varies it adds a session per request. The library's own in-memory store never removes one, and
 * a scheduled sweep leaves a burst between two sweeps unlimited, so the store itself has to
 * enforce the limits.
 */
class BoundedSessionServiceTest {

  private final TickingClock clock = new TickingClock();

  /** A clock the test moves by hand, so expiry needs no sleeping. */
  private static final class TickingClock extends Clock {

    private Instant now = Instant.parse("2026-09-10T10:00:00Z");

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(final ZoneId zone) {
      return this;
    }

    private void advance(final Duration amount) {
      now = now.plus(amount);
    }
  }

  private BoundedSessionService holding(final int maxSessions) {
    return new BoundedSessionService(maxSessions, Duration.ofMinutes(30), clock);
  }

  /** What the session advisors do for each question. */
  private static void ask(final BoundedSessionService store, final String id, final String text) {
    store.findOrCreate(CreateSessionRequest.builder().id(id).build());
    store.appendMessage(id, new UserMessage(text));
  }

  private static List<String> textsOf(final BoundedSessionService store, final String id) {
    return store.getActiveMessages(id).stream().map(Message::getText).toList();
  }

  @Test
  @DisplayName("a conversation is stored and read back")
  void storesAndReads() {
    final BoundedSessionService store = holding(10);
    ask(store, "a", "what day is PE?");
    ask(store, "a", "year 6");

    assertThat(textsOf(store, "a")).containsExactly("what day is PE?", "year 6");
    assertThat(textsOf(store, "someone-else")).isEmpty();
  }

  @Test
  @DisplayName("the session count never exceeds the cap")
  void capIsEnforced() {
    final BoundedSessionService store = holding(3);
    for (int i = 0; i < 100; i++) {
      ask(store, "session-" + i, "q" + i);
    }

    assertThat(store.size()).isEqualTo(3);
    assertThat(textsOf(store, "session-99")).containsExactly("q99");
    assertThat(store.findById("session-0")).isNull();
  }

  @Test
  @DisplayName("the least recently used goes first, not the oldest")
  void evictionIsLeastRecentlyUsed() {
    final BoundedSessionService store = holding(2);
    ask(store, "old-but-active", "first");
    ask(store, "dormant", "second");
    ask(store, "old-but-active", "third");

    ask(store, "newcomer", "fourth");

    assertThat(store.findById("old-but-active")).isNotNull();
    assertThat(store.findById("dormant")).isNull();
  }

  @Test
  @DisplayName("a conversation expires when idle, however long it has been going")
  void idleTimeRunsFromTheLastUse() {
    final BoundedSessionService store = holding(10);
    ask(store, "a", "q0");
    for (int i = 1; i <= 4; i++) {
      clock.advance(Duration.ofMinutes(29));
      ask(store, "a", "q" + i);
    }
    assertThat(textsOf(store, "a")).hasSize(5);

    clock.advance(Duration.ofMinutes(31));

    assertThat(textsOf(store, "a")).isEmpty();
    assertThat(store.size()).as("the read deletes it, rather than hiding it").isZero();
  }

  @Test
  @DisplayName("an expired session starts afresh rather than resuming")
  void expiredSessionStartsAfresh() {
    final BoundedSessionService store = holding(10);
    ask(store, "a", "yesterday's question");
    clock.advance(Duration.ofHours(1));

    ask(store, "a", "today's question");

    assertThat(textsOf(store, "a")).containsExactly("today's question");
  }

  @Test
  @DisplayName("a new session sweeps every expired one")
  void creatingSweeps() {
    final BoundedSessionService store = holding(10);
    ask(store, "a", "q");
    ask(store, "b", "q");
    clock.advance(Duration.ofHours(1));

    ask(store, "c", "q");

    assertThat(store.size()).isEqualTo(1);
  }

  @Test
  @DisplayName("an answer that arrives after its session has gone is dropped, not refused")
  void lateAnswerIsIgnored() {
    // The library stores the answer after the visitor has read it. A throw there would end the
    // stream with an error, and the page would add "Something went wrong" to a full answer.
    final BoundedSessionService store = holding(10);
    ask(store, "a", "q");
    store.delete("a");

    assertThatCode(() -> store.appendMessage("a", new AssistantMessage("late")))
        .doesNotThrowAnyException();
    assertThat(store.appendEvents("a", List.of(SessionEvent.builder()
        .sessionId("a").message(new AssistantMessage("late")).build()), 0)).isFalse();
    assertThat(store.compact("a", request -> true, ConversationMemory::keepRecentTurns)
        .isUnchanged()).isTrue();
    assertThat(store.size()).isZero();
  }

  @Test
  @DisplayName("compacting deletes what it drops, so a long conversation cannot keep growing")
  void compactionDeletes() {
    final BoundedSessionService store = holding(10);
    for (int i = 0; i < 50; i++) {
      ask(store, "a", "q" + i);
      store.appendMessage("a", new AssistantMessage("a" + i));
      store.compact("a", request -> true, ConversationMemory::keepRecentTurns);
    }

    // The whole log, not the active view: the library keeps compacted events by default.
    assertThat(store.getMessages("a")).hasSize(2 * ConversationMemory.TURNS_KEPT);
    assertThat(textsOf(store, "a")).startsWith("q40", "a40").endsWith("q49", "a49");
  }
}
