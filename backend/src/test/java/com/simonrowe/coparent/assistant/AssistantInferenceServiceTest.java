package com.simonrowe.coparent.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.simonrowe.coparent.config.CoparentProperties;
import com.simonrowe.coparent.model.Family;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.web.server.ResponseStatusException;

class AssistantInferenceServiceTest {

  private final ChatModel chatModel = mock(ChatModel.class);
  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
  private final AssistantInferenceService service = new AssistantInferenceService(
      chatModel, properties(), meterRegistry);

  @Test
  @SuppressWarnings("unchecked")
  void definesCompleteStrictInertToolCatalog() throws Exception {
    assertThat(service.toolCallbacks()).hasSize(21);
    for (var callback : service.toolCallbacks()) {
      final String schemaJson = callback.getToolDefinition().inputSchema();
      assertThat(schemaJson).doesNotContain("%s");
      final Map<String, Object> schema = new tools.jackson.databind.ObjectMapper()
          .readValue(schemaJson, new tools.jackson.core.type.TypeReference<>() { });
      assertThat(schema.get("type")).isEqualTo("object");
      assertThat(schema.get("additionalProperties")).isEqualTo(false);
      final Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
      assertThat(new LinkedHashSet<>((List<String>) schema.get("required")))
          .containsExactlyInAnyOrderElementsOf(properties.keySet());
    }
    assertThatThrownBy(() -> service.toolCallbacks().getFirst().call("{}"))
        .isInstanceOf(ToolExecutionException.class);
  }

  @Test
  @SuppressWarnings("unchecked")
  void constrainsRecurrenceToTheVocabularyTheCalendarRenders() throws Exception {
    for (final String tool : List.of("propose_create_event", "propose_update_event")) {
      final String schemaJson = service.toolCallbacks().stream()
          .filter(callback -> callback.getToolDefinition().name().equals(tool))
          .findFirst().orElseThrow().getToolDefinition().inputSchema();
      final Map<String, Object> properties = (Map<String, Object>)
          new tools.jackson.databind.ObjectMapper().readValue(schemaJson,
              new tools.jackson.core.type.TypeReference<Map<String, Object>>() { })
              .get("properties");
      final Map<String, Object> frequency =
          (Map<String, Object>) properties.get("recurringFrequency");
      assertThat((List<Object>) frequency.get("enum")).containsExactly("daily", "weekly", null);
      final Map<String, Object> days = (Map<String, Object>) ((Map<String, Object>)
          properties.get("recurringDays")).get("items");
      assertThat((List<Object>) days.get("enum")).containsExactly("monday", "tuesday",
          "wednesday", "thursday", "friday", "saturday", "sunday");
    }
  }

  @Test
  @SuppressWarnings("unchecked")
  void expensesAreProposedInPoundsWithTheFormsCategories() throws Exception {
    final String schemaJson = service.toolCallbacks().stream()
        .filter(callback -> callback.getToolDefinition().name().equals("propose_create_expense"))
        .findFirst().orElseThrow().getToolDefinition().inputSchema();
    final Map<String, Object> properties = (Map<String, Object>)
        new tools.jackson.databind.ObjectMapper().readValue(schemaJson,
            new tools.jackson.core.type.TypeReference<Map<String, Object>>() { })
            .get("properties");
    assertThat(properties).containsKeys("amount", "currency", "payerId", "sharePercent",
        "childIds", "timing");
    assertThat((List<Object>) ((Map<String, Object>) properties.get("category")).get("enum"))
        .containsExactly("activities", "childcare", "clothing", "education", "food", "medical",
            "other", "travel", null);
  }

  @Test
  @SuppressWarnings("unchecked")
  void tellsTheModelToWriteTwelveHourTimesAsTwentyFourHour() throws Exception {
    // A note saying "6-7pm" was stored as 06:00, with the model's own note admitting the pm.
    for (final String tool : List.of("propose_create_event", "propose_update_event")) {
      final String schemaJson = service.toolCallbacks().stream()
          .filter(callback -> callback.getToolDefinition().name().equals(tool))
          .findFirst().orElseThrow().getToolDefinition().inputSchema();
      final Map<String, Object> properties = (Map<String, Object>)
          new tools.jackson.databind.ObjectMapper().readValue(schemaJson,
              new tools.jackson.core.type.TypeReference<Map<String, Object>>() { })
              .get("properties");
      assertThat(((Map<String, Object>) properties.get("startTime")).get("description"))
          .asString().contains("6pm is 18:00");
      assertThat(((Map<String, Object>) properties.get("endTime")).get("description"))
          .asString().contains("6pm is 18:00");
    }

    when(chatModel.call(any(Prompt.class))).thenReturn(response(
        new AssistantMessage.ToolCall("one", "function", "propose_create_event",
            "{\"title\":\"Football training\"}")));
    service.propose(context(), new AssistantInputValidator.ValidatedInput("A note", null, null));
    final ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
    verify(chatModel).call(prompt.capture());
    assertThat(prompt.getValue().getInstructions().getFirst().getText())
        .contains("6pm is 18:00")
        .contains("both ends take the pm");
  }

  @Test
  void returnsMultipleToolCallsWithPrivateStrictOptions() {
    when(chatModel.call(any(Prompt.class))).thenReturn(response(
        new AssistantMessage.ToolCall("one", "function", "propose_create_event",
            "{\"title\":\"School fair\"}"),
        new AssistantMessage.ToolCall("two", "function", "propose_send_message",
            "{\"message\":\"Bring the form\"}")));

    final List<AssistantInferenceService.ProposedCall> calls = service.propose(context(),
        new AssistantInputValidator.ValidatedInput("A note", null, null));

    assertThat(calls).extracting(AssistantInferenceService.ProposedCall::name)
        .containsExactly("propose_create_event", "propose_send_message");
    final ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
    verify(chatModel).call(prompt.capture());
    final OpenAiChatOptions options = (OpenAiChatOptions) prompt.getValue().getOptions();
    assertThat(options.getModel()).isEqualTo("gpt-5.4-nano");
    assertThat(options.getReasoningEffort()).isEqualTo("none");
    assertThat(options.getParallelToolCalls()).isTrue();
    assertThat(options.getStrict()).isTrue();
    assertThat(prompt.getValue().getInstructions())
        .allSatisfy(message -> assertThat(message.getMetadata())
            .containsKey("coparent.assistant.suppress-content"));
    assertThat(meterRegistry.get("coparent.assistant.proposed.actions").summary().totalAmount())
        .isEqualTo(2);
  }

  @Test
  void treatsNoToolRefusalAsNoActionAndRejectsMalformedArguments() {
    when(chatModel.call(any(Prompt.class))).thenReturn(
        new ChatResponse(List.of(new Generation(new AssistantMessage("I cannot help")))));
    assertThat(service.propose(context(),
        new AssistantInputValidator.ValidatedInput("Nothing", null, null))).isEmpty();

    when(chatModel.call(any(Prompt.class))).thenReturn(response(
        new AssistantMessage.ToolCall("bad", "function", "propose_create_event", "{")));
    assertThatThrownBy(() -> service.propose(context(),
        new AssistantInputValidator.ValidatedInput("Bad", null, null)))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void answersDocumentLookupsAndReturnsOnlyTheProposalsMadeAfterThem() {
    when(chatModel.call(any(Prompt.class))).thenReturn(
        response(new AssistantMessage.ToolCall("look", "function", "find_documents",
                "{\"query\":\"passport\",\"childId\":null,\"section\":null}"),
            new AssistantMessage.ToolCall("early", "function", "propose_create_document",
                "{\"title\":\"Passport\"}")),
        response(new AssistantMessage.ToolCall("version", "function",
            "propose_add_document_version", "{\"documentId\":\"abc\"}")));
    final List<Map<String, Object>> asked = new java.util.ArrayList<>();

    final List<AssistantInferenceService.ProposedCall> calls = service.propose(context(),
        new AssistantInputValidator.ValidatedInput(null, "image/png", new byte[] {1}),
        arguments -> {
          asked.add(arguments);
          return List.of(Map.of("id", "abc", "title", "Passport"));
        });

    assertThat(calls).extracting(AssistantInferenceService.ProposedCall::name)
        .containsExactly("propose_add_document_version");
    assertThat(asked).singleElement().satisfies(arguments ->
        assertThat(arguments).containsEntry("query", "passport"));
    final ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
    verify(chatModel, org.mockito.Mockito.times(2)).call(prompt.capture());
    final var followUp = prompt.getAllValues().get(1).getInstructions();
    assertThat(followUp).hasSize(4);
    final ToolResponseMessage results = (ToolResponseMessage) followUp.get(3);
    assertThat(results.getResponses()).extracting(ToolResponseMessage.ToolResponse::id)
        .containsExactly("look", "early");
    assertThat(results.getResponses().getFirst().responseData()).contains("\"Passport\"");
    assertThat(followUp).allSatisfy(message -> assertThat(message.getMetadata())
        .containsKey("coparent.assistant.suppress-content"));
  }

  @Test
  void answersContactLookupsFromTheContactLookupAndDocumentLookupsFromTheOther() {
    when(chatModel.call(any(Prompt.class))).thenReturn(
        response(new AssistantMessage.ToolCall("people", "function", "find_contacts",
                "{\"query\":\"coach\",\"childId\":null,\"kind\":null}"),
            new AssistantMessage.ToolCall("papers", "function", "find_documents", "{}")),
        response(new AssistantMessage.ToolCall("update", "function",
            "propose_update_contact", "{\"contactId\":\"abc\"}")));
    final List<Map<String, Object>> askedContacts = new java.util.ArrayList<>();

    final List<AssistantInferenceService.ProposedCall> calls = service.propose(context(),
        new AssistantInputValidator.ValidatedInput("Coach Dave's new number", null, null),
        new AssistantInferenceService.Lookups(
            arguments -> List.of(Map.of("id", "doc", "title", "Passport")),
            arguments -> {
              askedContacts.add(arguments);
              return List.of(Map.of("id", "abc", "name", "Coach Dave"));
            }));

    assertThat(calls).extracting(AssistantInferenceService.ProposedCall::name)
        .containsExactly("propose_update_contact");
    assertThat(askedContacts).singleElement().satisfies(arguments ->
        assertThat(arguments).containsEntry("query", "coach"));
    final ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
    verify(chatModel, org.mockito.Mockito.times(2)).call(prompt.capture());
    final ToolResponseMessage results = (ToolResponseMessage) prompt.getAllValues().get(1)
        .getInstructions().get(3);
    assertThat(results.getResponses().get(0).responseData())
        .startsWith("{\"contacts\":").contains("Coach Dave");
    assertThat(results.getResponses().get(1).responseData())
        .startsWith("{\"documents\":").contains("Passport");
  }

  @Test
  @SuppressWarnings("unchecked")
  void contactsAreProposedWithTheFormsKindsAndAnUpdateLeavesEveryFieldOptional()
      throws Exception {
    for (final String tool : List.of("propose_create_contact", "propose_update_contact")) {
      final String schemaJson = service.toolCallbacks().stream()
          .filter(callback -> callback.getToolDefinition().name().equals(tool))
          .findFirst().orElseThrow().getToolDefinition().inputSchema();
      final Map<String, Object> properties = (Map<String, Object>)
          new tools.jackson.databind.ObjectMapper().readValue(schemaJson,
              new tools.jackson.core.type.TypeReference<Map<String, Object>>() { })
              .get("properties");
      assertThat((List<Object>) ((Map<String, Object>) properties.get("kind")).get("enum"))
          .containsExactly("SCHOOL", "HEALTH", "ACTIVITY", "CHILDCARE", "TUTORING", "FAMILY",
              "OTHER", null);
      assertThat(((Map<String, Object>) properties.get("name")).get("type").toString())
          .isEqualTo(tool.contains("update") ? "[string, null]" : "string");
    }
  }

  @Test
  void stopsAnsweringLookupsAfterTwoRounds() {
    when(chatModel.call(any(Prompt.class))).thenReturn(response(
        new AssistantMessage.ToolCall("look", "function", "find_documents", "{}"),
        new AssistantMessage.ToolCall("doc", "function", "propose_create_document",
            "{\"title\":\"Passport\"}")));

    final List<AssistantInferenceService.ProposedCall> calls = service.propose(context(),
        new AssistantInputValidator.ValidatedInput("A passport", null, null),
        arguments -> List.of());

    assertThat(calls).extracting(AssistantInferenceService.ProposedCall::name)
        .containsExactly("propose_create_document");
    verify(chatModel, org.mockito.Mockito.times(3)).call(any(Prompt.class));
  }

  @Test
  void theOldEntryPointAnswersLookupsWithNothing() {
    when(chatModel.call(any(Prompt.class))).thenReturn(
        response(new AssistantMessage.ToolCall("look", "function", "find_documents", "{}")),
        response(new AssistantMessage.ToolCall("none", "function", "no_action",
            "{\"reason\":\"nothing\"}")));
    assertThat(service.propose(context(),
        new AssistantInputValidator.ValidatedInput("Hello", null, null)))
        .extracting(AssistantInferenceService.ProposedCall::name).containsExactly("no_action");
  }

  @Test
  void rejectsUnknownToolCalls() {
    when(chatModel.call(any(Prompt.class))).thenReturn(response(
        new AssistantMessage.ToolCall("unknown", "function", "delete_the_family", "{}")));

    assertThatThrownBy(() -> service.propose(context(),
        new AssistantInputValidator.ValidatedInput("Bad", null, null)))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("unknown action type");
  }

  private static ChatResponse response(final AssistantMessage.ToolCall... calls) {
    final AssistantMessage output = AssistantMessage.builder()
        .content("")
        .toolCalls(List.of(calls))
        .build();
    return new ChatResponse(List.of(new Generation(output)));
  }

  private static AssistantContextFactory.Context context() {
    final ObjectId familyId = new ObjectId();
    final Instant now = Instant.parse("2026-09-22T10:00:00Z");
    final Family family = new Family(familyId, "Home", "Europe/London", List.of(), List.of(),
        List.of(), null, now, now);
    return new AssistantContextFactory.Context("{\"timeZone\":\"Europe/London\"}", family, now);
  }

  private static CoparentProperties properties() {
    return new CoparentProperties(true, "coparent", "http://localhost", "email",
        "noreply@example.com", false, "legacy",
        new CoparentProperties.Assistant(true, "gpt-5.4-nano"));
  }
}
