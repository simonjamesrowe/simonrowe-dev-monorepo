package com.simonrowe.agents;

import static org.assertj.core.api.Assertions.assertThat;

import com.embabel.agent.autoconfigure.models.openai.AgentOpenAiAutoConfiguration;
import com.embabel.agent.spi.support.springai.SpringAiLlmService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * The models our Embabel calls name, as Embabel's own auto-configuration registers them under the
 * shipped {@code application.yml}. The suite's {@code test} profile leaves that
 * auto-configuration out, so nothing else would notice an upgrade dropping a model or moving it
 * to another endpoint.
 */
class EmbabelModelsTest {

  private static final String COMPLETION = """
      {"id":"chatcmpl-1","object":"chat.completion","created":1,"model":"stub",\
      "choices":[{"index":0,"message":{"role":"assistant","content":"hello"},\
      "finish_reason":"stop"}],\
      "usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}""";

  private final List<String> paths = new CopyOnWriteArrayList<>();
  private HttpServer server;

  @BeforeEach
  void startStub() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      exchange.getRequestBody().readAllBytes();
      paths.add(exchange.getRequestURI().getPath());
      final byte[] reply = COMPLETION.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, reply.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(reply);
      }
    });
    server.start();
  }

  @AfterEach
  void stopStub() {
    server.stop(0);
  }

  @ParameterizedTest
  @ValueSource(strings = {"gpt-6-luna", "gpt-5.6-luna"})
  void isRegisteredOnceAndCallsChatCompletions(final String model) {
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withConfiguration(AutoConfigurations.of(AgentOpenAiAutoConfiguration.class))
        .withPropertyValues(
            "embabel.agent.platform.models.openai.api-key=test-key",
            "embabel.agent.platform.models.openai.base-url=http://127.0.0.1:%d/v1"
                .formatted(server.getAddress().getPort()))
        .run(context -> {
          assertThat(context).hasNotFailed();
          final List<SpringAiLlmService> registered = context
              .getBeansOfType(SpringAiLlmService.class).values().stream()
              .filter(llm -> model.equals(llm.getName()))
              .toList();
          assertThat(registered).hasSize(1);

          assertThat(registered.getFirst().getChatModel().call("hi")).isEqualTo("hello");
          assertThat(paths).containsExactly("/v1/chat/completions");
        });
  }
}
