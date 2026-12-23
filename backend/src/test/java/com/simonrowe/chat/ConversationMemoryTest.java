package com.simonrowe.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.compaction.CompactionRequest;
import org.springframework.ai.session.compaction.CompactionResult;

/** Which messages of a conversation are sent again with the next question. */
class ConversationMemoryTest {

  private static final Session SESSION = Session.builder().id("s").build();

  private static AssistantMessage call(final String id) {
    return AssistantMessage.builder().content("")
        .toolCalls(List.of(new AssistantMessage.ToolCall(id, "function", "search", "{}")))
        .build();
  }

  private static ToolResponseMessage result(final String id) {
    return ToolResponseMessage.builder()
        .responses(List.of(new ToolResponseMessage.ToolResponse(id, "search", "result " + id)))
        .build();
  }

  private static CompactionResult compact(final List<Message> messages) {
    return ConversationMemory.keepRecentTurns(CompactionRequest.of(SESSION, messages.stream()
        .map(message -> SessionEvent.builder().sessionId("s").message(message).build())
        .toList()));
  }

  private static List<Message> kept(final CompactionResult result) {
    return result.preservedEvents().stream().map(SessionEvent::getMessage).toList();
  }

  @Test
  @DisplayName("only the newest turn keeps its tool calls and results, and it keeps them all")
  void toolResultsAreKeptForTheNewestTurn() {
    final Message first = new UserMessage("what day is PE?");
    final Message firstAnswer = new AssistantMessage("Which year group?");
    final Message second = new UserMessage("year 6");
    final Message secondCall = call("2a");
    final Message secondResult = result("2a");
    final Message thirdCall = call("2b");
    final Message thirdResult = result("2b");
    final Message secondAnswer = new AssistantMessage("Tuesday.");

    final CompactionResult result = compact(List.of(first, call("1"), result("1"), firstAnswer,
        second, secondCall, secondResult, thirdCall, thirdResult, secondAnswer));

    assertThat(kept(result)).containsExactly(first, firstAnswer,
        second, secondCall, secondResult, thirdCall, thirdResult, secondAnswer);
  }

  @Test
  @DisplayName("nothing is rewritten when there is nothing to drop")
  void unchangedWhenShort() {
    assertThat(compact(List.of(new UserMessage("q"), call("1"), result("1"),
        new AssistantMessage("a"))).isUnchanged()).isTrue();
    assertThat(compact(List.of()).isUnchanged()).isTrue();
  }

  @Test
  @DisplayName("ten turns are kept, and always from a question")
  void olderTurnsAreDropped() {
    final List<Message> conversation = new ArrayList<>();
    for (int i = 1; i <= 12; i++) {
      conversation.add(new UserMessage("q" + i));
      conversation.add(new AssistantMessage("a" + i));
    }

    assertThat(kept(compact(conversation)))
        .hasSize(20)
        .first().isInstanceOf(UserMessage.class)
        .extracting(Message::getText).isEqualTo("q3");
  }
}
