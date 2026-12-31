package com.simonrowe.coparent.learning;

import static com.simonrowe.AdminTestAuth.ADMIN_AUTHORITY;
import static com.simonrowe.coparent.ViewerTestFamily.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.BrainwaveArchive;
import com.simonrowe.brainwave.BrainwaveMongo;
import com.simonrowe.brainwave.BrainwaveTestData;
import com.simonrowe.coparent.ViewerTestFamily;
import com.simonrowe.coparent.model.LearningEmail;
import com.simonrowe.coparent.persistence.InvitationRepository;
import java.util.stream.Collectors;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Linking a child in the game to one in CoParent, and what the family then sees. */
@TestPropertySource(properties = "coparent.enabled=true")
class LearningApiTest extends AbstractIntegrationTest {

  private static final String GAME = "/api/brainwave/family";

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongo;

  @Autowired
  private BrainwaveMongo game;

  @Autowired
  private BrainwaveArchive archive;

  @Autowired
  private InvitationRepository invitations;

  private ViewerTestFamily family;
  private String learning;
  private String pip;

  @BeforeEach
  void familyWithRobinAndGameWithPip() throws Exception {
    clean();
    family = ViewerTestFamily.create(mockMvc, invitations);
    learning = "/api/coparent/families/" + family.familyId + "/learning";
    pip = addToGame("Pip");
  }

  @AfterEach
  void clean() {
    ViewerTestFamily.clean(mongo);
    mongo.remove(new org.springframework.data.mongodb.core.query.Query(), LearningEmail.class);
    BrainwaveTestData.empty(game.template());
  }

  /** Alice, who set the game up. */
  private static JwtRequestPostProcessor owner() {
    return user("alice").authorities(ADMIN_AUTHORITY);
  }

  private String addToGame(final String name) throws Exception {
    final String added = send(post(GAME + "/children").with(owner()),
        "{\"nickname\":\"%s\",\"mascot\":\"fox\",\"year\":3}".formatted(name))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    return JsonPath.<java.util.List<String>>read(added,
        "$.children[?(@.nickname=='%s')].id".formatted(name)).getFirst();
  }

  private ResultActions send(final MockHttpServletRequestBuilder call, final String body)
      throws Exception {
    return mockMvc.perform(call.contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private ResultActions link(final String child, final String coparentChildId) throws Exception {
    return send(put(GAME + "/children/" + child + "/coparent").with(owner()),
        "{\"coparentChildId\":%s}".formatted(
            coparentChildId == null ? "null" : "\"" + coparentChildId + "\""));
  }

  private ResultActions look(final String who) throws Exception {
    return mockMvc.perform(get(learning).with(user(who)));
  }

  @Test
  void everyoneWhoSeesTheChildSeesTheirWeekFromLinkingUntilUnlinking() throws Exception {
    family.addViewer("grandma", false, false);
    look("bob").andExpect(status().isOk()).andExpect(jsonPath("$.children", hasSize(0)));
    mockMvc.perform(get(learning + "/" + family.childId).with(user("bob")))
        .andExpect(status().isNotFound());

    mockMvc.perform(get(GAME + "/coparent").with(owner())).andExpect(status().isOk())
        .andExpect(jsonPath("$.choices[*].name", contains("Robin")))
        .andExpect(jsonPath("$.links", hasSize(0)));
    link(pip, family.childId).andExpect(status().isOk())
        .andExpect(jsonPath("$.links[0].childId").value(pip))
        .andExpect(jsonPath("$.links[0].coparentChildId").value(family.childId));

    for (final String who : new String[] {"alice", "bob", "grandma"}) {
      look(who).andExpect(status().isOk())
          .andExpect(jsonPath("$.children[0].childId").value(family.childId))
          .andExpect(jsonPath("$.children[0].week.days", hasSize(7)))
          .andExpect(content().string(not(containsString("allergy"))));
      mockMvc.perform(get(learning + "/" + family.childId).with(user(who)))
          .andExpect(status().isOk()).andExpect(jsonPath("$.known", hasSize(4)));
    }
    look("alice").andExpect(jsonPath("$.gameUrl").isNotEmpty());
    look("grandma").andExpect(jsonPath("$.gameUrl").isEmpty());
    look("stranger").andExpect(status().isNotFound());

    link(pip, null).andExpect(status().isOk()).andExpect(jsonPath("$.links", hasSize(0)));
    look("bob").andExpect(jsonPath("$.children", hasSize(0)));
  }

  @Test
  void wellDoneFromCoParentIsTheSameOneTheGameShows() throws Exception {
    link(pip, family.childId);
    family.addViewer("grandma", false, false);
    final String praise = learning + "/" + family.childId + "/praise";
    send(post(praise).with(user("grandma")), "{\"text\":\"Brilliant!\",\"signed\":\"Nana\"}")
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].text").value("Brilliant!"));
    send(post(praise).with(user("grandma")), "{\"text\":\" \",\"signed\":\"Nana\"}")
        .andExpect(status().isBadRequest());
    send(post(praise).with(user("stranger")), "{\"text\":\"Hello\",\"signed\":\"X\"}")
        .andExpect(status().isNotFound());

    mockMvc.perform(get(GAME + "/children/" + pip + "/praise").with(owner()))
        .andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].signed").value("Nana"));
    mockMvc.perform(get(praise).with(user("bob"))).andExpect(jsonPath("$", hasSize(1)));
  }

  /** Bob is a parent of another family, and Robin is not in it. */
  @Test
  void childIsReachedOnlyThroughTheirOwnFamily() throws Exception {
    link(pip, family.childId);
    final String other = JsonPath.read(send(post("/api/coparent/families").with(user("eve")),
        "{\"name\":\"Eve's\",\"timeZone\":\"Europe/London\"}").andReturn().getResponse()
        .getContentAsString(), "$.id");
    final String theirs = "/api/coparent/families/" + other + "/learning";
    mockMvc.perform(get(theirs).with(user("eve"))).andExpect(status().isOk())
        .andExpect(jsonPath("$.children", hasSize(0)));
    mockMvc.perform(get(theirs + "/" + family.childId).with(user("eve")))
        .andExpect(status().isNotFound());
    send(post(theirs + "/" + family.childId + "/praise").with(user("eve")),
        "{\"text\":\"Hello\",\"signed\":\"Eve\"}").andExpect(status().isNotFound());
  }

  @Test
  void ownerLinksOnlyTheirOwnChildrenAndEachOnce() throws Exception {
    final String ziggy = addToGame("Ziggy");
    link(pip, "507f1f77bcf86cd799439011").andExpect(status().isBadRequest());
    link(pip, "nonsense").andExpect(status().isBadRequest());
    link(pip, family.childId).andExpect(status().isOk());
    link(ziggy, family.childId).andExpect(status().isConflict());
    link("no-such-child", family.childId).andExpect(status().isNotFound());

    // Somebody who only views a family is offered none of its children.
    family.addViewer("grandma", true, true);
    mockMvc.perform(get(GAME + "/coparent")
        .with(user("grandma").authorities(ADMIN_AUTHORITY))).andExpect(status().isOk())
        .andExpect(jsonPath("$.choices", hasSize(0)))
        .andExpect(jsonPath("$.people", hasSize(0)));
  }

  @Test
  void ownerIsOfferedEverybodyElseWhoHasJoinedTheirFamily() throws Exception {
    family.inviteViewer("alice", "grandma", false, false);
    mockMvc.perform(get(GAME + "/coparent").with(owner())).andExpect(status().isOk())
        .andExpect(jsonPath("$.people[*].email", contains("bob@example.com")));
    ViewerTestFamily.clean(mongo);
    mockMvc.perform(get(GAME + "/coparent").with(owner()))
        .andExpect(jsonPath("$.people", hasSize(0)));

    family = ViewerTestFamily.create(mockMvc, invitations);
    family.addViewer("grandma", false, false);
    mockMvc.perform(get(GAME + "/coparent").with(owner()))
        .andExpect(jsonPath("$.people[*].email", contains("bob@example.com",
            "grandma@example.com")))
        .andExpect(jsonPath("$.people[1].name").value("Pat"));
  }

  @Test
  void childRemovedFromEitherSideIsNoLongerShown() throws Exception {
    link(pip, family.childId);
    mockMvc.perform(delete("/api/coparent/children/" + family.childId).with(user("alice")))
        .andExpect(status().isOk());
    look("bob").andExpect(jsonPath("$.children", hasSize(0)));
    mockMvc.perform(get(learning + "/" + family.childId).with(user("bob")))
        .andExpect(status().isNotFound());
    mockMvc.perform(get(GAME + "/coparent").with(owner()))
        .andExpect(jsonPath("$.choices", hasSize(0))).andExpect(jsonPath("$.links", hasSize(1)));
    link(pip, null).andExpect(status().isOk());
  }

  @Test
  void weeklyEmailIsOnUntilThatPersonTurnsItOff() throws Exception {
    look("bob").andExpect(jsonPath("$.weeklyEmail").value(true));
    send(put(learning + "/email").with(user("bob")), "{\"on\":false}").andExpect(status().isOk())
        .andExpect(jsonPath("$.weeklyEmail").value(false));
    look("bob").andExpect(jsonPath("$.weeklyEmail").value(false));
    look("alice").andExpect(jsonPath("$.weeklyEmail").value(true));
    send(put(learning + "/email").with(user("bob")), "{}").andExpect(status().isBadRequest());
  }

  @Test
  void linkComesBackWithBackupAndIsStillLimitedToOneChild() throws Exception {
    link(pip, family.childId);
    final var backup = BrainwaveArchive.COLLECTIONS.stream().collect(Collectors.toMap(
        name -> name, name -> game.template().findAll(Document.class, name)));
    link(pip, null);

    archive.restore(backup);

    look("bob").andExpect(jsonPath("$.children", hasSize(1)));
    link(addToGame("Ziggy"), family.childId).andExpect(status().isConflict());
    assertThat(game.template().indexOps("children").getIndexInfo())
        .anyMatch(index -> index.getName().equals("idx_brainwave_child_coparent"));
  }
}
