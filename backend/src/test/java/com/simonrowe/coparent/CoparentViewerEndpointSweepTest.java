package com.simonrowe.coparent;

import static com.simonrowe.coparent.ViewerTestFamily.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.BrainwaveMongo;
import com.simonrowe.brainwave.BrainwaveTestData;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.coparent.shared.FamilyPermissionCoverage;
import com.simonrowe.coparent.shared.NoFamilyScope;
import com.simonrowe.coparent.shared.RequiresFamilyPermission;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * The mechanical guard behind family viewers (spec 059 §6): calls every CoParent endpoint as a
 * viewer holding both grants, the most a viewer can hold, and fails unless the endpoint refuses
 * them or is on {@link #VIEWER_ALLOWED}. A new endpoint is therefore refused to viewers, and
 * tested as refused, without anyone remembering to add it here.
 *
 * <p>Every endpoint is called with an empty body. The permission check runs before the body is
 * read, so a refusal is always 403, never a validation 400 that would hide a missing check.
 */
@TestPropertySource(properties = "coparent.enabled=true")
class CoparentViewerEndpointSweepTest extends AbstractIntegrationTest {

  /** What a viewer may call: method and route. Everything else must answer 403. */
  private static final Set<String> VIEWER_ALLOWED = Set.of(
      "GET /api/coparent/families/{familyId}",
      "GET /api/coparent/families/{familyId}/parents",
      "GET /api/coparent/families/{familyId}/children",
      "GET /api/coparent/children/{childId}",
      "GET /api/coparent/families/{familyId}/events",
      "GET /api/coparent/families/{familyId}/events/{eventId}",
      "GET /api/coparent/families/{familyId}/event-categories",
      "GET /api/coparent/families/{familyId}/event-categories/{categoryId}",
      "GET /api/coparent/families/{familyId}/contacts",
      "GET /api/coparent/families/{familyId}/contacts/{contactId}",
      "GET /api/coparent/families/{familyId}/documents",
      "GET /api/coparent/families/{familyId}/documents/{documentId}",
      "GET /api/coparent/families/{familyId}/documents/{documentId}/files/{fileId}",
      // How a child is getting on in the learning game. Sending a well done changes nothing in the
      // family, and the email switch is the viewer's own.
      "GET /api/coparent/families/{familyId}/learning",
      "GET /api/coparent/families/{familyId}/learning/{childId}",
      "GET /api/coparent/families/{familyId}/learning/{childId}/praise",
      "POST /api/coparent/families/{familyId}/learning/{childId}/praise",
      "PUT /api/coparent/families/{familyId}/learning/email",
      // Run last, because it ends the viewer's membership.
      "POST /api/coparent/families/{familyId}/viewers/leave");

  /** What an endpoint a viewer may call needs to be sent. The rest are sent nothing. */
  private static final Map<String, String> BODIES = Map.of(
      "POST /api/coparent/families/{familyId}/learning/{childId}/praise",
      "{\"text\":\"Well done!\",\"signed\":\"Grandma\"}",
      "PUT /api/coparent/families/{familyId}/learning/email", "{\"on\":false}");

  /**
   * The endpoints that are about no single family. Listed so a new one is a reviewed decision:
   * each acts only on what the signed-in caller owns.
   */
  private static final Set<String> NOT_FAMILY_SCOPED = Set.of(
      "GET /api/coparent/me",
      "POST /api/coparent/me",
      "PATCH /api/coparent/me",
      "GET /api/coparent/families",
      "POST /api/coparent/families",
      "POST /api/coparent/invitations/accept",
      // What an invitation link is for, before sign-in: the token is the only key to it.
      "POST /api/coparent/invitations/preview",
      // Invitations to the caller's own address, none of their families yet.
      "GET /api/coparent/invitations/mine",
      "GET /api/coparent/assistant/config",
      "GET /api/coparent/passkeys/status",
      "POST /api/coparent/passkeys/registration/options",
      "POST /api/coparent/passkeys/registration",
      "POST /api/coparent/passkeys/unlock/options",
      "POST /api/coparent/passkeys/unlock",
      "POST /api/coparent/passkeys/sign-in/options",
      "POST /api/coparent/passkeys/sign-in",
      "DELETE /api/coparent/passkeys/unlock");

  private static final Pattern VARIABLE = Pattern.compile("\\{([A-Za-z]++)[^}]*+}");

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongoTemplate;

  @Autowired
  private BrainwaveMongo game;

  @Autowired
  private InvitationRepository invitations;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping mappings;

  @Autowired
  private FamilyPermissionCoverage coverage;

  private ViewerTestFamily family;

  @BeforeEach
  void setUp() throws Exception {
    ViewerTestFamily.clean(mongoTemplate);
    family = ViewerTestFamily.create(mockMvc, invitations);
  }

  @AfterEach
  void tearDown() {
    ViewerTestFamily.clean(mongoTemplate);
  }

  @Test
  void everyCoparentEndpointDeclaresWhoMayCallIt() {
    assertThat(coverage.problems()).isEmpty();
    final Set<String> unscoped = new TreeSet<>();
    endpoints().forEach(endpoint -> {
      if (endpoint.method().hasMethodAnnotation(NoFamilyScope.class)) {
        unscoped.add(endpoint.key());
      }
    });
    assertThat(unscoped).containsExactlyInAnyOrderElementsOf(NOT_FAMILY_SCOPED);
  }

  @Test
  void viewerIsRefusedEveryEndpointNotOnTheAllowList() throws Exception {
    final Map<String, String> ids = fixtures();
    family.addViewer("grandma", true, true);

    final List<String> wrong = new ArrayList<>();
    final List<Endpoint> allowedLast = new ArrayList<>();
    for (final Endpoint endpoint : endpoints()) {
      if (!endpoint.method().hasMethodAnnotation(RequiresFamilyPermission.class)) {
        continue;
      }
      if (VIEWER_ALLOWED.contains(endpoint.key())) {
        allowedLast.add(endpoint);
        continue;
      }
      final int status = call(endpoint, ids, "grandma");
      if (status != 403) {
        wrong.add("%s answered %d to a viewer, expected 403".formatted(endpoint.key(), status));
      }
    }
    allowedLast.sort((a, b) -> Boolean.compare(a.key().endsWith("/leave"),
        b.key().endsWith("/leave")));
    for (final Endpoint endpoint : allowedLast) {
      final int status = call(endpoint, ids, "grandma");
      if (status < 200 || status >= 300) {
        wrong.add("%s answered %d to a viewer, expected 2xx".formatted(endpoint.key(), status));
      }
    }
    assertThat(allowedLast).extracting(Endpoint::key)
        .containsExactlyInAnyOrderElementsOf(VIEWER_ALLOWED);
    assertThat(wrong).isEmpty();
  }

  /**
   * The same sweep for someone who is a parent of one family and a viewer of this one, against
   * this one: the family-scoped check, not "is a parent somewhere", is what refuses them.
   */
  @Test
  void parentOfAnotherFamilyWhoViewsThisOneIsRefusedToo() throws Exception {
    final Map<String, String> ids = fixtures();
    mockMvc.perform(post("/api/coparent/families").with(user("aunt"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Aunt's family\",\"timeZone\":\"Europe/London\"}"))
        .andExpect(status().isCreated());
    family.addViewer("aunt", false, false);

    final List<String> wrong = new ArrayList<>();
    for (final Endpoint endpoint : endpoints()) {
      if (endpoint.method().hasMethodAnnotation(RequiresFamilyPermission.class)
          && !VIEWER_ALLOWED.contains(endpoint.key())) {
        final int status = call(endpoint, ids, "aunt");
        if (status != 403) {
          wrong.add("%s answered %d, expected 403".formatted(endpoint.key(), status));
        }
      }
    }
    assertThat(wrong).isEmpty();
  }

  /** Real ids for every path variable an allowed endpoint reads, and stand-ins for the rest. */
  private Map<String, String> fixtures() throws Exception {
    final Map<String, String> ids = new HashMap<>();
    ids.put("familyId", family.familyId);
    ids.put("childId", family.childId);
    BrainwaveTestData.linkedChild(game.template(), family.childId);
    ids.put("parentId", family.aliceId);
    ids.put("eventId", family.event("alice", "school", "Sports day", ""));
    ids.put("date", "2026-12-10");
    final MvcResult categories = mockMvc.perform(post(
            "/api/coparent/families/{familyId}/event-categories", family.familyId)
            .with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Clubs\",\"icon\":\"star\",\"color\":\"#336699\"}"))
        .andExpect(status().isCreated()).andReturn();
    ids.put("categoryId", JsonPath.read(categories.getResponse().getContentAsString(), "$.id"));
    ids.put("contactId", family.contact("School office"));
    final String[] document = family.document("Passport", true);
    ids.put("documentId", document[0]);
    ids.put("fileId", document[1]);
    final MvcResult conversation = mockMvc.perform(post(
            "/api/coparent/families/{familyId}/conversations/permission", family.familyId)
            .with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"subject":"School trip","type":"travel","childId":"%s",
                 "description":"May Robin attend?"}""".formatted(family.childId)))
        .andExpect(status().isCreated()).andReturn();
    final String body = conversation.getResponse().getContentAsString();
    ids.put("conversationId", JsonPath.read(body, "$.id"));
    ids.put("permissionId", JsonPath.read(body, "$.permissionRequest.id"));
    ids.put("invitationId", invitations.findAll().getFirst().id().toHexString());
    // Variables only refused endpoints read: the refusal comes before any lookup, so a
    // well-formed id that names nothing is enough.
    for (final String name : List.of("batchId", "actionId", "requestId", "offerId",
        "expenseId", "receiptId", "settlementId", "suggestionId", "uploadId",
        "transactionId", "viewerId", "concernId", "evidenceId")) {
      ids.put(name, new ObjectId().toHexString());
    }
    return ids;
  }

  private int call(final Endpoint endpoint, final Map<String, String> ids, final String who)
      throws Exception {
    final List<Object> values = new ArrayList<>();
    final Matcher matcher = VARIABLE.matcher(endpoint.pattern());
    while (matcher.find()) {
      final String value = ids.get(matcher.group(1));
      assertThat(value).as("a fixture for {%s} in %s; add one to fixtures()",
          matcher.group(1), endpoint.key()).isNotNull();
      values.add(value);
    }
    // A multipart-only route would not even match a JSON request (415), so it is sent the kind
    // of request it accepts, still with nothing in it.
    final var builder = endpoint.multipart()
        ? multipart(endpoint.httpMethod(), endpoint.pattern(), values.toArray())
        : request(endpoint.httpMethod(), endpoint.pattern(), values.toArray())
            .contentType(MediaType.APPLICATION_JSON)
            .content(BODIES.getOrDefault(endpoint.key(), "{}"));
    return mockMvc.perform(builder.with(user(who))).andReturn().getResponse().getStatus();
  }

  private List<Endpoint> endpoints() {
    final List<Endpoint> found = new ArrayList<>();
    mappings.getHandlerMethods().forEach((info, method) -> {
      if (!method.getBeanType().getName().startsWith("com.simonrowe.coparent.")) {
        return;
      }
      for (final String pattern : info.getPatternValues()) {
        final boolean multipart = info.getConsumesCondition().getConsumableMediaTypes()
            .contains(MediaType.MULTIPART_FORM_DATA);
        info.getMethodsCondition().getMethods().forEach(verb -> found.add(
            new Endpoint(HttpMethod.valueOf(verb.name()), pattern, method, multipart)));
      }
    });
    found.sort((a, b) -> a.key().compareTo(b.key()));
    return found;
  }

  private record Endpoint(HttpMethod httpMethod, String pattern, HandlerMethod method,
      boolean multipart) {
    String key() {
      return httpMethod.name() + " " + pattern;
    }
  }
}
