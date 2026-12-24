package com.simonrowe.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * A conversation of several questions, with tools, as OpenAI receives it.
 *
 * <p>The guardrail, the session advisors, the tool loop and the retrieval advisor only work in one
 * order, and the wrong order still answers: it classifies the same question once per tool round,
 * remembers a question that was turned away, or stores the retrieved documents as if the visitor
 * had typed them. So this streams through the real client and reads the requests off the wire.
 */
class ChatConversationWireTest {

  private static final String GUARDRAIL_MODEL = "gpt-4o-mini";

  private final ObjectMapper json = new ObjectMapper();
  private final List<JsonNode> requests = new CopyOnWriteArrayList<>();
  private final VectorStore vectorStore = mock(VectorStore.class);
  private final BoundedSessionService sessions =
      new BoundedSessionService(10, Duration.ofMinutes(30), Clock.systemUTC());
  private HttpServer server;
  private ChatClient chat;

  @BeforeEach
  void startStub() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      final JsonNode request = json.readTree(exchange.getRequestBody().readAllBytes());
      requests.add(request);
      final boolean stream = request.path("stream").asBoolean();
      final byte[] reply = (stream ? streamed(request) : verdict(request))
          .getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders()
          .add("Content-Type", stream ? "text/event-stream" : "application/json");
      exchange.sendResponseHeaders(200, reply.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(reply);
      }
    });
    server.start();
    when(vectorStore.similaritySearch(any(SearchRequest.class)))
        .thenReturn(List.of(new Document("RETRIEVED BACKGROUND")));
    final OpenAiChatModel model = OpenAiChatModel.builder()
        .options(OpenAiChatOptions.builder()
            .model("gpt-6-luna")
            .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
            .apiKey("test-key")
            .maxRetries(0)
            .build())
        .build();
    chat = ChatClient.builder(model)
        .defaultOptions(ChatConfig.chatOptions())
        .defaultSystem("SYSTEM PROMPT")
        .defaultAdvisors(ConversationMemory.advisors(sessions))
        .defaultAdvisors(
            new GuardrailAdvisor(model, new GuardrailVerdictRegistry()),
            ContextAwareQuestionAnswerAdvisor.builder(vectorStore).build())
        .defaultTools(new LookupTool())
        .build();
  }

  @AfterEach
  void stopStub() {
    server.stop(0);
  }

  /** The guardrail's answer. The gate's own prompt mentions the weather too, hence the "is". */
  private static String verdict(final JsonNode request) {
    return """
        {"id":"c","object":"chat.completion","created":1,"model":"stub","choices":[{"index":0,\
        "message":{"role":"assistant","content":"%s"},"finish_reason":"stop"}]}"""
        .formatted(request.toString().contains("is the weather") ? "OFF_TOPIC" : "SAFE");
  }

  /** The chat model's: a tool call for each new question, then an answer from its result. */
  private String streamed(final JsonNode request) {
    final List<JsonNode> messages = messages(request);
    final boolean toolsAnswered =
        "tool".equals(messages.get(messages.size() - 1).path("role").asString());
    final String id = "call-" + requests.size();
    final String delta = toolsAnswered
        ? """
          {"role":"assistant","content":"ANSWER %d"}""".formatted(requests.size())
        : """
          {"role":"assistant","tool_calls":[{"index":0,"id":"%s","type":"function",\
          "function":{"name":"searchBlogs","arguments":"{\\"query\\":\\"x\\"}"}}]}""".formatted(id);
    final String chunk = """
        {"id":"c","object":"chat.completion.chunk","created":1,"model":"stub",\
        "choices":[{"index":0,"delta":%s,"finish_reason":%s}]}""";
    return """
        data: %s

        data: %s

        data: [DONE]

        """.formatted(chunk.formatted(delta, "null"),
            chunk.formatted("{}", toolsAnswered ? "\"stop\"" : "\"tool_calls\""));
  }

  private String ask(final String sessionId, final String question) {
    return chat.prompt().user(question)
        .advisors(SessionAdvisors.session(sessionId))
        .stream().chatResponse()
        .filter(response -> response.getResult() != null)
        .map(response -> Objects.requireNonNullElse(
            response.getResult().getOutput().getText(), ""))
        .collect(Collectors.joining())
        .block(Duration.ofSeconds(20));
  }

  private static List<JsonNode> messages(final JsonNode request) {
    return List.copyOf(request.path("messages").values());
  }

  private List<JsonNode> chatRequests() {
    return requests.stream().filter(r -> !GUARDRAIL_MODEL.equals(r.path("model").asString()))
        .toList();
  }

  private long guardrailCalls() {
    return requests.size() - (long) chatRequests().size();
  }

  private static List<String> rolesOf(final JsonNode request) {
    return messages(request).stream().map(m -> m.path("role").asString()).toList();
  }

  @Test
  @DisplayName("a follow-up carries the conversation, with tool results from the last turn only")
  void followUpsCarryTheConversation() {
    assertThat(ask("s", "What has he written about Kafka?")).startsWith("ANSWER");
    assertThat(ask("s", "Any newer?")).startsWith("ANSWER");
    assertThat(ask("s", "And Spring?")).startsWith("ANSWER");

    final List<JsonNode> turns = chatRequests();
    assertThat(turns).as("a tool round and an answer, for each of three questions").hasSize(6);
    assertThat(rolesOf(turns.get(0))).containsExactly("system", "user");
    assertThat(rolesOf(turns.get(1))).containsExactly("system", "user", "assistant", "tool");
    assertThat(rolesOf(turns.get(2))).containsExactly(
        "system", "user", "assistant", "tool", "assistant", "user");
    assertThat(rolesOf(turns.get(4))).containsExactly(
        "system", "user", "assistant", "user", "assistant", "tool", "assistant", "user");
  }

  @Test
  @DisplayName("each question is classified once, however many rounds of tools it takes")
  void guardrailRunsOncePerQuestion() {
    ask("s", "What has he written about Kafka?");
    ask("s", "Any newer?");

    assertThat(guardrailCalls()).isEqualTo(2);
  }

  @Test
  @DisplayName("a question that was turned away is not remembered")
  void declinedQuestionsAreForgotten() {
    assertThat(ask("s", "What is the weather?")).isEqualTo(GuardrailAdvisor.PIVOT_MESSAGE);
    assertThat(chatRequests()).isEmpty();

    ask("s", "What has he written about Kafka?");

    assertThat(chatRequests().get(0).toString()).doesNotContain("is the weather");
  }

  @Test
  @DisplayName("retrieved background goes with the current question and is never remembered")
  void retrievedBackgroundIsNotStored() {
    ask("s", "What has he written about Kafka?");
    ask("s", "Any newer?");

    for (final JsonNode turn : chatRequests()) {
      assertThat(turn.toString().split("RETRIEVED BACKGROUND", -1)).hasSize(2);
    }
    final ArgumentCaptor<SearchRequest> searches = ArgumentCaptor.forClass(SearchRequest.class);
    Mockito.verify(vectorStore, Mockito.atLeastOnce()).similaritySearch(searches.capture());
    assertThat(searches.getAllValues()).extracting(SearchRequest::getQuery).containsOnly(
        "What has he written about Kafka?",
        "What has he written about Kafka? Any newer?");
  }

  @Test
  @DisplayName("sessions do not see each other")
  void sessionsAreSeparate() {
    ask("one", "What has he written about Kafka?");
    ask("two", "Any newer?");

    assertThat(chatRequests().get(2).toString()).doesNotContain("Kafka");
  }

  /** Any tool will do; the stub always asks for it. */
  static final class LookupTool {

    @Tool(description = "Looks up Simon's blog posts")
    String searchBlogs(final String query) {
      return "tool result";
    }
  }
}
