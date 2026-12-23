package com.simonrowe.chat;

import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.CompactionRequest;
import org.springframework.ai.session.compaction.CompactionResult;

/**
 * What both chats remember of a conversation, as Spring AI session advisors.
 *
 * <p>The last ten questions and answers are kept as they were said. What the tools returned is
 * kept for the newest turn only, so a follow-up ("which of those is on a Saturday?") can be
 * answered from what was just looked up. Older tool results are dropped with the calls that asked
 * for them: every message kept here is sent again with every later question, and one Term Time
 * search can return 12,000 characters.
 *
 * <p>Calls and results always go together. OpenAI rejects a conversation holding one without the
 * other, and that would only show once a conversation was long enough to split a pair.
 */
public final class ConversationMemory {

  static final int TURNS_KEPT = 10;

  private static final String STRATEGY = "recent-turns";

  private ConversationMemory() {
  }

  /**
   * The advisors that give a chat client memory of the session named by
   * {@link SessionAdvisors#session(String)}.
   *
   * @param sessions where conversations are held
   * @return the advisors; a request that names no session is refused by them
   */
  public static List<Advisor> advisors(final SessionService sessions) {
    return SessionAdvisors.builder(sessions)
        .compaction(request -> true, ConversationMemory::keepRecentTurns)
        .build();
  }

  /**
   * Runs when a turn has finished, so the newest turn is the one just answered.
   *
   * @param request the conversation so far
   * @return what to drop and what to keep
   */
  static CompactionResult keepRecentTurns(final CompactionRequest request) {
    final List<SessionEvent> dropped = new ArrayList<>();
    final List<SessionEvent> kept = new ArrayList<>();
    int turn = 0;
    for (final SessionEvent event : request.events()) {
      if (event.isTurnStart()) {
        turn++;
      }
      final int turnsSince = request.currentTurnCount() - turn;
      if (turnsSince >= TURNS_KEPT || (turnsSince > 0 && isToolExchange(event))) {
        dropped.add(event);
      } else {
        kept.add(event);
      }
    }
    return dropped.isEmpty()
        ? CompactionResult.unchanged()
        : new CompactionResult(dropped, List.of(), kept, List.of(), 0, STRATEGY);
  }

  private static boolean isToolExchange(final SessionEvent event) {
    return event.hasToolCalls() || event.getMessage() instanceof ToolResponseMessage;
  }
}
