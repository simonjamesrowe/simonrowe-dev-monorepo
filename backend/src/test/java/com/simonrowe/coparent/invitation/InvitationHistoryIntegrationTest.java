package com.simonrowe.coparent.invitation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import java.util.List;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

/** An invitation's history: what each send really did, who may read it, and link openings. */
@TestPropertySource(properties = "coparent.enabled=true")
class InvitationHistoryIntegrationTest extends AbstractIntegrationTest {

  private static final List<String> COLLECTIONS = List.of(
      V043CreateCoparentCollections.FAMILIES,
      V043CreateCoparentCollections.PARENTS,
      V043CreateCoparentCollections.INVITATIONS,
      V043CreateCoparentCollections.ONBOARDING,
      V043CreateCoparentCollections.AUDITS,
      "family_viewers");

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongoTemplate;

  @Autowired
  private InvitationRepository invitations;

  @BeforeEach
  @AfterEach
  void cleanCollections() {
    COLLECTIONS.forEach(collection -> mongoTemplate.getCollection(collection)
        .deleteMany(new Document()));
  }

  /** Email is off in tests, so every send must say it was not emailed: never "sent". */
  @Test
  void countsEverySendWithWhatTheMailerReallyDid() throws Exception {
    final String familyId = createFamily();
    final String id = invite(familyId, "bob@example.com");
    mockMvc.perform(post("/api/coparent/invitations/{id}/resend", id).with(alice()))
        .andExpect(status().isOk());
    mockMvc.perform(post("/api/coparent/invitations/{id}/email", id).with(alice())
            .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"rob@example.com\"}"))
        .andExpect(status().isOk());
    mockMvc.perform(get("/api/coparent/invitations/{id}/link", id).with(alice()))
        .andExpect(status().isOk());

    mockMvc.perform(get("/api/coparent/invitations/{id}/history", id).with(alice()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.counts.invitations", is(3)))
        .andExpect(jsonPath("$.counts.emailed", is(0)))
        .andExpect(jsonPath("$.counts.notEmailed", is(3)))
        .andExpect(jsonPath("$.counts.linksCopied", is(1)))
        .andExpect(jsonPath("$.entries", hasSize(4)))
        .andExpect(jsonPath("$.entries[0].delivery", is("not-sent")))
        .andExpect(jsonPath("$.entries[0].inferred", is(false)))
        .andExpect(jsonPath("$.entries[0].email", is("bob@example.com")))
        .andExpect(jsonPath("$.entries[2].action", is("change-email")))
        .andExpect(jsonPath("$.entries[2].email", is("rob@example.com")))
        .andExpect(jsonPath("$.token").doesNotExist());
  }

  @Test
  void openingTheLinkIsRecordedOnceAnHourWithNobodyNamed() throws Exception {
    final String familyId = createFamily();
    final String id = invite(familyId, "bob@example.com");
    final Invitation invitation = invitations.findById(new ObjectId(id)).orElseThrow();
    for (int i = 0; i < 3; i++) {
      mockMvc.perform(post("/api/coparent/invitations/preview")
              .contentType(MediaType.APPLICATION_JSON)
              .content("{\"token\":\"" + invitation.token() + "\"}"))
          .andExpect(status().isOk());
    }

    mockMvc.perform(get("/api/coparent/invitations/{id}/history", id).with(alice()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.counts.opened", is(1)))
        .andExpect(jsonPath("$.lastOpenedAt").isNotEmpty());
    final Document opened = mongoTemplate.getCollection(V043CreateCoparentCollections.AUDITS)
        .find(new Document("action", "opened")).first();
    assertThat(opened).isNotNull();
    assertThat(opened.getString("performedBy"))
        .isEqualTo(InvitationHistoryService.OPENED_BY);
    assertThat(opened.get("changes", Document.class)).isEmpty();
  }

  /** The invitee, once joined, and anyone outside the family, never see the history. */
  @Test
  void onlyWhoeverMayResendItCanReadIt() throws Exception {
    final String familyId = createFamily();
    final String bobsInvitation = invite(familyId, "bob@example.com");
    final Invitation invitation = invitations.findById(new ObjectId(bobsInvitation)).orElseThrow();
    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("bob", "bob@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + invitation.token() + "\"}"))
        .andExpect(status().isOk());

    mockMvc.perform(get("/api/coparent/invitations/{id}/history", bobsInvitation)
            .with(user("bob", "bob@example.com")))
        .andExpect(status().isForbidden());
    mockMvc.perform(get("/api/coparent/invitations/{id}/history", bobsInvitation)
            .with(user("mallory", "mallory@example.com")))
        .andExpect(result -> assertThat(
            result.getResponse().getStatus()).isIn(403, 404));
    mockMvc.perform(get("/api/coparent/invitations/{id}/history", bobsInvitation).with(alice()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status", is("accepted")));
  }

  private String createFamily() throws Exception {
    mockMvc.perform(get("/api/coparent/me").with(alice())).andExpect(status().isOk());
    final MvcResult result = mockMvc.perform(post("/api/coparent/families")
            .with(alice())
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"name":"Example Family","timeZone":"Europe/London","fullName":"Alice"}
                """))
        .andExpect(status().isCreated()).andReturn();
    return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
  }

  private String invite(final String familyId, final String email) throws Exception {
    final MvcResult result = mockMvc.perform(post(
            "/api/coparent/families/{familyId}/invitations", familyId)
            .with(alice())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"role\":\"co-parent\"}"))
        .andExpect(status().isCreated()).andReturn();
    return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
  }

  private JwtRequestPostProcessor alice() {
    return user("alice", "alice@example.com");
  }

  private JwtRequestPostProcessor user(final String subject, final String email) {
    return jwt().jwt(token -> token.subject("auth0|" + subject)
        .claim("https://coparents.simonrowe.dev/email", email));
  }
}
