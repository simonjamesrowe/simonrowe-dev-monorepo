package com.simonrowe.brainwave;

import static com.simonrowe.AdminTestAuth.ADMIN_AUTHORITY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Who can open the grown-ups' pages, and what a helper can do there. */
class HelpersApiTest extends AbstractIntegrationTest {

  private static final String FAMILY = "/api/brainwave/family";
  private static final String HELPERS = FAMILY + "/helpers";
  /** Everything a helper may not do. Adding to this list, or taking from it, is a decision. */
  private static final Set<String> OWNER_ONLY = Set.of("PUT /reminder", "POST /children",
      "DELETE /children/{id}", "GET /children/{id}/download", "POST /helpers",
      "POST /helpers/{id}/email", "DELETE /helpers/{id}",
      "GET /coparent", "PUT /children/{id}/coparent");

  @Autowired
  private BrainwaveMongo mongo;

  @Autowired
  private BrainwaveArchive archive;

  @Autowired
  private WordBook book;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping mappings;

  private String pip;

  @BeforeEach
  void ownerWithOneChild() throws Exception {
    BrainwaveTestData.empty(mongo.template());
    WordLibrary.seed(mongo.template(), book, Instant.now());
    pip = JsonPath.read(send(post(FAMILY + "/children").with(owner()),
        "{\"nickname\":\"Pip\",\"mascot\":\"fox\",\"year\":3}").andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString(), "$.children[0].id");
  }

  private static JwtRequestPostProcessor owner() {
    return jwt().jwt(token -> token.subject("owner")
        .claim("https://coparents.simonrowe.dev/email", "owner@example.com"))
        .authorities(ADMIN_AUTHORITY);
  }

  /** Somebody with an ordinary sign-in and no role. */
  private static JwtRequestPostProcessor signedIn(final String email) {
    return jwt().jwt(token -> token.subject("auth0|" + email)
        .claim("https://coparents.simonrowe.dev/email", email));
  }

  private ResultActions send(final MockHttpServletRequestBuilder call, final String body)
      throws Exception {
    return mockMvc.perform(call.contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private ResultActions add(final String name, final String email) throws Exception {
    return send(post(HELPERS).with(owner()), """
        {"name":"%s","email":"%s","from":"Robin"}""".formatted(name, email));
  }

  private String onlyHelper() {
    return mongo.template().findAll(Helper.class).getFirst().id();
  }

  private ResultActions open(final JwtRequestPostProcessor who) throws Exception {
    return mockMvc.perform(get(FAMILY).with(who));
  }

  @Test
  void helperIsInAsSoonAsTheyAreAddedAndOutAsSoonAsTheyAreRemoved() throws Exception {
    open(signedIn("alex@example.com")).andExpect(status().isForbidden())
        .andExpect(jsonPath("$.message").value("This account can’t open this game."));
    add(" Alex  Lee ", " Alex@Example.com ").andExpect(status().isOk())
        .andExpect(jsonPath("$.owned.name").value("Robin"))
        .andExpect(jsonPath("$.owned.helpers[0].name").value("Alex Lee"))
        .andExpect(jsonPath("$.owned.helpers[0].email").value("alex@example.com"))
        // Email is off in tests, and the owner has to be able to see that it was not sent.
        .andExpect(jsonPath("$.owned.helpers[0].emailedOn").isEmpty())
        .andExpect(jsonPath("$.owned.helpers[0].seenOn").isEmpty());

    open(signedIn("ALEX@example.com")).andExpect(status().isOk())
        .andExpect(jsonPath("$.children[*].nickname", contains("Pip")))
        .andExpect(jsonPath("$.owned").isEmpty())
        .andExpect(content().string(not(containsString("@example.com"))));
    open(owner()).andExpect(jsonPath("$.owned.helpers[0].seenOn").isNotEmpty());

    final String trying = JsonPath.read(mockMvc.perform(post(FAMILY + "/children/" + pip + "/try")
        .with(signedIn("alex@example.com"))).andExpect(status().isOk()).andReturn().getResponse()
        .getContentAsString(), "$.token");
    mockMvc.perform(delete(HELPERS + "/" + onlyHelper()).with(owner())).andExpect(status().isOk())
        .andExpect(jsonPath("$.owned.helpers", hasSize(0)));
    open(signedIn("alex@example.com")).andExpect(status().isForbidden());
    mockMvc.perform(get("/api/brainwave/play/home").header(PlaySessionFilter.HEADER, trying))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void addressCountsOnlyWhenAuth0HasVerifiedIt() throws Exception {
    add("Alex", "alex@example.com");
    open(jwt().jwt(token -> token.subject("auth0|x").claim("email", "alex@example.com")
        .claim("email_verified", false))).andExpect(status().isForbidden());
  }

  /** Calls every address, so a new one is shut to strangers and open to helpers by default. */
  @Test
  void strangersReachNothingAndHelpersEverythingButTheOwnersJobs() throws Exception {
    add("Alex", "alex@example.com");
    final Set<String> refused = new TreeSet<>();
    int called = 0;
    for (final var mapping : mappings.getHandlerMethods().keySet()) {
      for (final String path : mapping.getPatternValues()) {
        if (!path.startsWith(FAMILY)) {
          continue;
        }
        final HttpMethod method =
            mapping.getMethodsCondition().getMethods().iterator().next().asHttpMethod();
        final String name = method + " " + path.substring(FAMILY.length());
        assertThat(call(method, path, signedIn("stranger@example.com")).getStatus())
            .as("a stranger calling %s", name).isEqualTo(403);
        final MockHttpServletResponse helper = call(method, path, signedIn("alex@example.com"));
        assertThat(helper.getStatus()).as("a helper calling %s", name).isNotEqualTo(401);
        if (helper.getStatus() == 403) {
          refused.add(name);
        }
        called++;
      }
    }
    assertThat(called).isGreaterThan(20);
    assertThat(refused).containsExactlyInAnyOrderElementsOf(OWNER_ONLY);
    open(owner()).andExpect(jsonPath("$.children", hasSize(1)))
        .andExpect(jsonPath("$.owned.helpers", hasSize(1)));
  }

  private MockHttpServletResponse call(final HttpMethod method, final String path,
      final JwtRequestPostProcessor who) throws Exception {
    if (path.endsWith("/scan")) {
      return mockMvc.perform(multipart(path).file("photo", new byte[0]).with(who)).andReturn()
          .getResponse();
    }
    return send(request(method, path.replaceAll("\\{\\w+}", "1")).with(who), "{}").andReturn()
        .getResponse();
  }

  @Test
  void wellDoneReachesTheChildOnceAndTheGrownUpsSeeThatItDid() throws Exception {
    add("Alex", "alex@example.com");
    final JwtRequestPostProcessor alex = signedIn("alex@example.com");
    final String praise = FAMILY + "/children/" + pip + "/praise";
    for (final String wrong : List.of("{}", "{\"text\":\"Hi\"}",
        "{\"text\":\"%s\",\"signed\":\"Alex\"}".formatted("x".repeat(141)))) {
      send(post(praise).with(alex), wrong).andExpect(status().isBadRequest());
    }
    send(post(praise).with(alex), "{\"text\":\" Well done! \",\"signed\":\"Auntie Alex\"}")
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].text").value("Well done!"))
        .andExpect(jsonPath("$[0].seenOn").isEmpty());

    // Seeing it while trying the game as the child leaves it for the child.
    see(JsonPath.read(mockMvc.perform(post(FAMILY + "/children/" + pip + "/try").with(alex))
        .andReturn().getResponse().getContentAsString(), "$.token"));
    mockMvc.perform(get(praise).with(owner())).andExpect(jsonPath("$[0].seenOn").isEmpty());

    see(play());
    mockMvc.perform(get(praise).with(owner())).andExpect(jsonPath("$[0].seenOn").isNotEmpty())
        .andExpect(jsonPath("$[0].signed").value("Auntie Alex"));
  }

  /** Signs Pip in on a laptop, choosing their pictures. */
  private String play() throws Exception {
    final String laptop = JsonPath.read(send(post(FAMILY + "/devices").with(owner()),
        "{\"label\":\"Laptop\"}").andReturn().getResponse().getContentAsString(), "$.token");
    return JsonPath.read(send(post("/api/brainwave/play/pictures")
        .header(PlaySessionFilter.HEADER, laptop), """
        {"childId":"%s","pictures":["bike","moon","socks"]}""".formatted(pip)).andReturn()
        .getResponse().getContentAsString(), "$.token");
  }

  private void see(final String token) throws Exception {
    final MockHttpServletRequestBuilder waiting =
        get("/api/brainwave/play/praise").header(PlaySessionFilter.HEADER, token);
    final String id = JsonPath.read(mockMvc.perform(waiting).andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].signed").value("Auntie Alex")).andReturn().getResponse()
        .getContentAsString(), "$[0].id");
    mockMvc.perform(post("/api/brainwave/play/praise/{id}/seen", id)
        .header(PlaySessionFilter.HEADER, token)).andExpect(status().isNoContent());
    mockMvc.perform(waiting).andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void helperChangesSettingsPicturesWordsAndWhatComesNext() throws Exception {
    add("Alex", "alex@example.com");
    final JwtRequestPostProcessor alex = signedIn("alex@example.com");
    final String child = FAMILY + "/children/" + pip;
    send(put(child).with(alex), "{\"nickname\":\"Pippa\",\"mascot\":\"owl\",\"year\":4}")
        .andExpect(status().isOk()).andExpect(jsonPath("$.children[0].nickname").value("Pippa"));
    mockMvc.perform(delete(child + "/pictures").with(alex)).andExpect(status().isOk());
    send(post(child + "/words").with(alex), "{\"words\":[\"knight\"]}").andExpect(status().isOk())
        .andExpect(jsonPath("$.children[0].words", hasSize(1)));
    send(put(child + "/topic").with(alex), "{}").andExpect(status().isOk());
    mockMvc.perform(get(child + "/progress").with(alex)).andExpect(status().isOk());
    send(post(FAMILY + "/devices").with(alex), "{\"label\":\"Alex's laptop\"}")
        .andExpect(status().isOk());
    mockMvc.perform(delete(child).with(alex)).andExpect(status().isForbidden()).andExpect(
        jsonPath("$.message").value("Only the person who set the game up can do that."));
  }

  @Test
  void twoGrownUpsTryingOneChildDoNotShareTheCopy() throws Exception {
    add("Alex", "alex@example.com");
    final String path = FAMILY + "/children/" + pip + "/try";
    final String first = JsonPath.read(mockMvc.perform(post(path).with(owner())).andReturn()
        .getResponse().getContentAsString(), "$.token");
    mockMvc.perform(post(path).with(signedIn("alex@example.com"))).andExpect(status().isOk());
    mockMvc.perform(get("/api/brainwave/play/home").header(PlaySessionFilter.HEADER, first))
        .andExpect(status().isOk());
  }

  @Test
  void addressCanBeAddedOnceAndHasToLookLikeOne() throws Exception {
    add("Alex", "alex@example.com").andExpect(status().isOk());
    add("Alex again", "ALEX@example.com").andExpect(status().isConflict());
    add("Alex", "alex").andExpect(status().isBadRequest());
    add(" ", "sam@example.com").andExpect(status().isBadRequest());
    send(post(HELPERS).with(owner()), "{\"name\":\"Sam\",\"email\":\"sam@example.com\"}")
        .andExpect(status().isBadRequest());
    mockMvc.perform(post(HELPERS + "/" + onlyHelper() + "/email").with(owner()))
        .andExpect(status().isFailedDependency());
  }

  @Test
  void anotherOwnerCannotTouchThisFamilysHelpers() throws Exception {
    add("Alex", "alex@example.com");
    final JwtRequestPostProcessor other =
        jwt().jwt(token -> token.subject("other")).authorities(ADMIN_AUTHORITY);
    mockMvc.perform(delete(HELPERS + "/" + onlyHelper()).with(other))
        .andExpect(status().isNotFound());
    open(signedIn("alex@example.com")).andExpect(status().isOk());
  }

  @Test
  void ownerReadsWhatHelpersSay() throws Exception {
    add("Alex", "alex@example.com");
    final JwtRequestPostProcessor alex = signedIn("alex@example.com");
    send(post(FAMILY + "/feedback").with(alex), "{\"text\":\" More maths please. \"}")
        .andExpect(status().isNoContent());
    for (final String wrong : List.of("{}", "{\"text\":\" \"}",
        "{\"text\":\"%s\"}".formatted("x".repeat(2001)))) {
      send(post(FAMILY + "/feedback").with(alex), wrong).andExpect(status().isBadRequest());
    }
    open(owner()).andExpect(jsonPath("$.owned.feedback", hasSize(1)))
        .andExpect(jsonPath("$.owned.feedback[0].name").value("Alex"))
        .andExpect(jsonPath("$.owned.feedback[0].text").value("More maths please."));
  }

  @Test
  void restoringAnOlderBackupDoesNotLetRemovedHelperBackIn() throws Exception {
    add("Alex", "alex@example.com");
    final var backup = BrainwaveArchive.COLLECTIONS.stream().collect(
        java.util.stream.Collectors.toMap(name -> name, name -> mongo.template()
            .findAll(org.bson.Document.class, name)));
    mockMvc.perform(delete(HELPERS + "/" + onlyHelper()).with(owner())).andExpect(status().isOk());
    add("Sam", "sam@example.com");

    archive.restore(backup);

    open(signedIn("alex@example.com")).andExpect(status().isForbidden());
    open(owner()).andExpect(status().isOk()).andExpect(jsonPath("$.children", hasSize(1)));
    add("Sam", "sam@example.com").andExpect(status().isOk());
    add("Sam", "sam@example.com").andExpect(status().isConflict());
  }
}
