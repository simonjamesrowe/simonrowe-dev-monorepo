package com.simonrowe.school.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.withSettings;

import com.simonrowe.school.SchoolProperties;
import com.simonrowe.school.usage.SchoolUsageRecorder;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.session.SessionService;

/**
 * Term Time's conversation memory.
 *
 * <p>Term Time shipped with none: {@link SchoolChatService} takes the {@code ChatClient.Builder}
 * so it can set its own model and cache key, and so inherits none of the portfolio chat's default
 * advisors. The visible effect was an assistant that asked "which year group?" and then, on being
 * told, had no idea why it had asked. What is remembered, and how much, is shared with the
 * portfolio chat and tested in {@code ConversationMemoryTest} and
 * {@code BoundedSessionServiceTest}.
 */
class SchoolChatMemoryTest {

  private static SchoolChatService serviceWith(final SessionService sessions) {
    return new SchoolChatService(
        mock(ChatClient.Builder.class),
        mock(SchoolQueryService.class),
        mock(com.simonrowe.school.retrieval.SchoolRetrievalService.class),
        mock(SchoolTopicGuardrail.class),
        new SchoolProperties(
            true, null, List.of(), List.of(), null, null, null, 0, null, null, null, 0L,
            null, null),
        mock(SchoolBudget.class),
        mock(SchoolUsageRecorder.class),
        sessions);
  }

  private static ChatClient.ChatClientRequestSpec mockRequest() {
    return mock(ChatClient.ChatClientRequestSpec.class,
        withSettings().defaultAnswer(org.mockito.Answers.RETURNS_SELF));
  }

  @Test
  @DisplayName("a turn with a session id gets conversation memory")
  void memoryIsAttachedForOneSession() {
    final SchoolChatService service = serviceWith(mock(SessionService.class));
    final ChatClient.ChatClientRequestSpec request = mockRequest();

    service.remembering(request, "school-abc123");

    verify(request).advisors(anyList());
  }

  @Test
  @DisplayName("a turn with no session id gets NO memory, rather than a shared default one")
  void noSessionIdMeansNoMemory() {
    // The session advisors refuse a request that names no session, so attaching them here would
    // fail every call to POST /api/school/chat. Naming a made-up one would be worse: every
    // anonymous caller would share one history they could all read.
    final SchoolChatService service = serviceWith(mock(SessionService.class));

    for (String sessionId : new String[] {null, "", "   "}) {
      final ChatClient.ChatClientRequestSpec request = mockRequest();
      assertThat(service.remembering(request, sessionId)).isSameAs(request);
      verify(request, never()).advisors(anyList());
    }
  }

  @Test
  @DisplayName("forget clears the conversation, and tolerates a missing id")
  void forgetClearsOneConversation() {
    final SessionService sessions = mock(SessionService.class);
    final SchoolChatService service = serviceWith(sessions);

    service.forget("school-abc123");
    service.forget(null);
    service.forget("  ");

    verify(sessions).delete("school-abc123");
    verifyNoMoreInteractions(sessions);
  }
}
