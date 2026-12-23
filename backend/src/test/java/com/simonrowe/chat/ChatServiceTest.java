package com.simonrowe.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.session.SessionService;
import reactor.core.publisher.Flux;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

  @Mock
  private ChatClient chatClient;

  @Mock
  private SessionService sessionService;

  @Mock
  private ChatClient.ChatClientRequestSpec requestSpec;

  @Mock
  private ChatClient.StreamResponseSpec streamResponseSpec;

  @Mock
  private ChatTurnTracer turnTracer;

  @InjectMocks
  private ChatService chatService;

  /** Passes the supplier straight through so these tests still exercise the real chat client. */
  @BeforeEach
  void passThroughTracer() {
    lenient().when(turnTracer.trace(any(), any(), any()))
        .thenAnswer(invocation -> invocation
            .<java.util.function.Supplier<Flux<ChatResponse>>>getArgument(2).get());
  }

  private static ChatResponse chatResponseWithText(final String text) {
    return ChatResponse.builder()
        .generations(List.of(new Generation(new AssistantMessage(text))))
        .build();
  }

  private void stubStreamChain(final String message, final ChatResponse... responses) {
    given(chatClient.prompt()).willReturn(requestSpec);
    given(requestSpec.user(message)).willReturn(requestSpec);
    given(requestSpec.advisors(any(Consumer.class))).willReturn(requestSpec);
    given(requestSpec.toolContext(anyMap())).willReturn(requestSpec);
    given(requestSpec.stream()).willReturn(streamResponseSpec);
    given(streamResponseSpec.chatResponse()).willReturn(Flux.just(responses));
  }

  @Test
  void processMessageCallsChatClientWithCorrectSessionIdAndReturnsFlux() {
    final String sessionId = "session-abc";
    final String message = "Hello, who are you?";
    final ChatResponse expected = chatResponseWithText("I am an AI.");

    stubStreamChain(message, expected);

    final List<ChatResponse> responses =
        chatService.processMessage(sessionId, message).collectList().block();

    assertThat(responses).hasSize(1);
    assertThat(responses.get(0).getResult().getOutput().getText()).isEqualTo("I am an AI.");

    verify(chatClient).prompt();
    verify(requestSpec).user(message);
    verify(requestSpec).advisors(any(Consumer.class));
    verify(requestSpec).stream();
    verify(streamResponseSpec).chatResponse();
  }

  @Test
  void processMessageRecordsSessionActivityForSessionId() {
    final String sessionId = "session-xyz";
    final String message = "Tell me about yourself.";

    stubStreamChain(message, chatResponseWithText("response"));

    final Instant before = Instant.now();
    chatService.processMessage(sessionId, message).blockLast();
    final Instant after = Instant.now();

    final Instant recorded = chatService.getSessionActivity().get(sessionId);
    assertThat(recorded).isNotNull();
    assertThat(recorded).isAfterOrEqualTo(before);
    assertThat(recorded).isBeforeOrEqualTo(after);
  }

  @Test
  void evictSessionRemovesSessionFromActivityMap() {
    final String sessionId = "session-to-evict";
    final String message = "A message.";

    stubStreamChain(message, chatResponseWithText("response"));

    chatService.processMessage(sessionId, message).blockLast();
    assertThat(chatService.getSessionActivity()).containsKey(sessionId);

    chatService.evictSession(sessionId);

    assertThat(chatService.getSessionActivity()).doesNotContainKey(sessionId);
  }

  @Test
  void evictSessionDeletesTheConversation() {
    final String sessionId = "session-memory-clear";

    chatService.evictSession(sessionId);

    verify(sessionService).delete(sessionId);
  }

  @Test
  void evictSessionForNonExistentSessionIdDoesNotThrow() {
    chatService.evictSession("nonexistent-session");

    verify(sessionService).delete("nonexistent-session");
    assertThat(chatService.getSessionActivity()).doesNotContainKey("nonexistent-session");
  }
}
