package com.simonrowe.coparent.invitation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.passkey.RecentSignIn;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import java.time.Instant;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Invitation lifecycle contract tests, including recipient and one-time-token rules. */
@TestPropertySource(properties = "coparent.enabled=true")
class InvitationApiIntegrationTest extends AbstractIntegrationTest {

  private static final List<String> COLLECTIONS = List.of(
      V043CreateCoparentCollections.FAMILIES,
      V043CreateCoparentCollections.PARENTS,
      V043CreateCoparentCollections.INVITATIONS,
      V043CreateCoparentCollections.ONBOARDING,
      V043CreateCoparentCollections.AUDITS);

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongoTemplate;

  @Autowired
  private InvitationRepository invitations;

  @MockitoSpyBean
  private InvitedParents invitedParents;

  @MockitoBean
  private RecentSignIn recentSignIn;

  @BeforeEach
  @AfterEach
  void cleanCollections() {
    COLLECTIONS.forEach(collection -> mongoTemplate.getCollection(collection)
        .deleteMany(new Document()));
  }

  @Test
  void createsRedactedInvitationAndRejectsDuplicate() throws Exception {
    final String familyId = createFamily();

    mockMvc.perform(post("/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice", "alice@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"bob@example.com\",\"role\":\"co-parent\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.email", is("bob@example.com")))
        .andExpect(jsonPath("$.token").doesNotExist());

    mockMvc.perform(post("/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice", "alice@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"bob@example.com\",\"role\":\"co-parent\"}"))
        .andExpect(status().isBadRequest());

    mockMvc.perform(get("/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].token").doesNotExist());
  }

  @Test
  void intendedRecipientAcceptsOnceAndJoinsFamily() throws Exception {
    final String familyId = createFamily();
    createInvitation(familyId, "bob@example.com");
    final Invitation invitation = invitations.findAll().getFirst();

    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("bob", "bob@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + invitation.token() + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.family.id", is(familyId)))
        .andExpect(jsonPath("$.invitation.status", is("accepted")))
        .andExpect(jsonPath("$.invitation.token").doesNotExist());

    mockMvc.perform(get("/api/coparent/families/{familyId}", familyId)
            .with(user("bob", "bob@example.com")))
        .andExpect(status().isOk());
    assertThatOneParentWasAdded(familyId);
  }

  @Test
  void wrongRecipientAndExpiredInvitationCreateNoMembership() throws Exception {
    final String familyId = createFamily();
    createInvitation(familyId, "bob@example.com");
    Invitation invitation = invitations.findAll().getFirst();

    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("mallory", "mallory@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + invitation.token() + "\"}"))
        .andExpect(status().isForbidden());

    invitation = invitations.save(new Invitation(invitation.id(), invitation.familyId(),
        invitation.email(), invitation.role(), invitation.status(), invitation.token(),
        invitation.sentAt(), Instant.now().minusSeconds(1), null, null, null, null,
        invitation.createdAt(), Instant.now(), null));
    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("bob", "bob@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + invitation.token() + "\"}"))
        .andExpect(status().isBadRequest());

    mockMvc.perform(get("/api/coparent/families/{familyId}", familyId)
            .with(user("bob", "bob@example.com")))
        .andExpect(status().isNotFound());
  }

  @Test
  void cancelAndResendRespectTerminalStates() throws Exception {
    final String familyId = createFamily();
    final String invitationId = createInvitation(familyId, "bob@example.com");

    mockMvc.perform(post("/api/coparent/invitations/{id}/cancel", invitationId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status", is("canceled")));
    mockMvc.perform(post("/api/coparent/invitations/{id}/resend", invitationId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void primaryParentGetsTheCurrentLinkWithoutRotatingIt() throws Exception {
    final String familyId = createFamily();
    final String invitationId = createInvitation(familyId, "bob@example.com");
    final Invitation invitation = invitations.findAll().getFirst();

    mockMvc.perform(get("/api/coparent/invitations/{id}/link", invitationId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url",
            is("http://localhost:5173/invitations/accept#token=" + invitation.token())))
        .andExpect(jsonPath("$.email", is("bob@example.com")))
        .andExpect(jsonPath("$.expiresAt").exists())
        .andExpect(jsonPath("$.token").doesNotExist());

    // Copying the link must not invalidate the one already emailed.
    final Invitation after = invitations.findById(invitation.id()).orElseThrow();
    assertThat(after.token()).isEqualTo(invitation.token());
    assertThat(after.status()).isEqualTo("pending");

    // The link still only works for the invited address.
    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("mallory", "mallory@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + invitation.token() + "\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void onlyThePrimaryParentOfTheFamilyCanGetTheLink() throws Exception {
    final String familyId = createFamily();
    createInvitation(familyId, "bob@example.com");
    final Invitation bobsInvitation = invitations.findAll().getFirst();
    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("bob", "bob@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + bobsInvitation.token() + "\"}"))
        .andExpect(status().isOk());
    final String carolsInvitationId = createInvitation(familyId, "carol@example.com");

    mockMvc.perform(get("/api/coparent/invitations/{id}/link", carolsInvitationId)
            .with(user("bob", "bob@example.com")))
        .andExpect(status().isForbidden());
    mockMvc.perform(get("/api/coparent/invitations/{id}/link", carolsInvitationId)
            .with(user("mallory", "mallory@example.com")))
        .andExpect(status().isNotFound());
  }

  @Test
  void expiredAndCanceledInvitationsHaveNoLink() throws Exception {
    final String familyId = createFamily();
    final String bobsId = createInvitation(familyId, "bob@example.com");
    final Invitation bob = invitations.findAll().getFirst();
    invitations.save(new Invitation(bob.id(), bob.familyId(), bob.email(), bob.role(),
        bob.status(), bob.token(), bob.sentAt(), Instant.now().minusSeconds(1), null, null,
        null, null, bob.createdAt(), Instant.now(), null));

    mockMvc.perform(get("/api/coparent/invitations/{id}/link", bobsId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.url").doesNotExist());

    final String carolsId = createInvitation(familyId, "carol@example.com");
    mockMvc.perform(post("/api/coparent/invitations/{id}/cancel", carolsId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isOk());
    mockMvc.perform(get("/api/coparent/invitations/{id}/link", carolsId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.url").doesNotExist());
  }

  @Test
  void changingTheEmailKeepsTheReservedParentAndRetiresTheOldLink() throws Exception {
    final String familyId = createFamily();
    final String invitationId = createInvitation(familyId, "rhian.old@example.com");
    final String oldToken = invitations.findAll().getFirst().token();
    final String reservedId = invitedParentId(familyId);

    mockMvc.perform(changeEmail(invitationId, "Rhian.New@Example.com", "alice"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id", is(invitationId)))
        .andExpect(jsonPath("$.email", is("rhian.new@example.com")))
        .andExpect(jsonPath("$.status", is("pending")))
        .andExpect(jsonPath("$.token").doesNotExist());

    // The same reserved parent, now at the new address: nothing named them is orphaned.
    mockMvc.perform(get("/api/coparent/families/{familyId}/parents", familyId)
            .param("includeInvited", "true").with(user("alice", "alice@example.com")))
        .andExpect(jsonPath("$", hasSize(2)))
        .andExpect(jsonPath("$[?(@.id=='" + reservedId + "')].email")
            .value("rhian.new@example.com"))
        .andExpect(jsonPath("$[?(@.id=='" + reservedId + "')].status").value("invited"));

    final Invitation moved = invitations.findById(new ObjectId(invitationId)).orElseThrow();
    assertThat(moved.token()).isNotEqualTo(oldToken);
    // The link emailed to the old address no longer works, for either address.
    mockMvc.perform(accept("rhian", "rhian.old@example.com", oldToken))
        .andExpect(status().isNotFound());
    mockMvc.perform(accept("rhian", "rhian.old@example.com", moved.token()))
        .andExpect(status().isForbidden());

    mockMvc.perform(accept("rhian", "rhian.new@example.com", moved.token()))
        .andExpect(status().isOk());
    mockMvc.perform(get("/api/coparent/families/{familyId}/parents", familyId)
            .with(user("alice", "alice@example.com")))
        .andExpect(jsonPath("$", hasSize(2)))
        .andExpect(jsonPath("$[?(@.id=='" + reservedId + "')].status").value("active"));
  }

  @Test
  void expiredOrCancelledInvitationCanGoToNewAddress() throws Exception {
    final String familyId = createFamily();
    final String invitationId = createInvitation(familyId, "bob@example.com");
    final String reservedId = invitedParentId(familyId);
    final Invitation bob = invitations.findAll().getFirst();
    invitations.save(new Invitation(bob.id(), bob.familyId(), bob.email(), bob.role(),
        bob.status(), bob.token(), bob.sentAt(), Instant.now().minusSeconds(1), null, null,
        null, null, bob.createdAt(), Instant.now(), null));
    mockMvc.perform(get("/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice", "alice@example.com")))
        .andExpect(jsonPath("$[0].status", is("expired")));

    mockMvc.perform(changeEmail(invitationId, "robert@example.com", "alice"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status", is("pending")));
    final Invitation renewed = invitations.findById(bob.id()).orElseThrow();
    assertThat(renewed.expiresAt()).isAfter(Instant.now());

    mockMvc.perform(post("/api/coparent/invitations/{id}/cancel", invitationId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isOk());
    mockMvc.perform(changeEmail(invitationId, "bobby@example.com", "alice"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status", is("pending")))
        .andExpect(jsonPath("$.canceledAt").doesNotExist());
    // Cancelling left the parent uninvited; the new address re-opens that same parent.
    assertThat(invitedParentId(familyId)).isEqualTo(reservedId);
  }

  @Test
  void changingTheEmailRefusesWhatWouldDuplicateOrLoseSomeone() throws Exception {
    final String familyId = createFamily();
    final String bobsId = createInvitation(familyId, "bob@example.com");
    createInvitation(familyId, "carol@example.com");

    mockMvc.perform(changeEmail(bobsId, "bob@example.com", "alice"))
        .andExpect(status().isBadRequest());
    mockMvc.perform(changeEmail(bobsId, "carol@example.com", "alice"))
        .andExpect(status().isBadRequest());
    mockMvc.perform(changeEmail(bobsId, "alice@example.com", "alice"))
        .andExpect(status().isBadRequest());
    mockMvc.perform(changeEmail(bobsId, "not-an-email", "alice"))
        .andExpect(status().isBadRequest());

    final Invitation bob = invitations.findById(new ObjectId(bobsId)).orElseThrow();
    mockMvc.perform(accept("bob", "bob@example.com", bob.token())).andExpect(status().isOk());
    mockMvc.perform(changeEmail(bobsId, "robert@example.com", "alice"))
        .andExpect(status().isBadRequest());
    assertThat(invitations.findById(bob.id()).orElseThrow().email()).isEqualTo("bob@example.com");

    // Only the primary parent may redirect an invitation, as only they may invite.
    final String carolsId = invitations.findAll().stream()
        .filter(invitation -> "carol@example.com".equals(invitation.email()))
        .findFirst().orElseThrow().id().toHexString();
    mockMvc.perform(changeEmail(carolsId, "caroline@example.com", "bob"))
        .andExpect(status().isForbidden());
    mockMvc.perform(changeEmail(carolsId, "caroline@example.com", "mallory"))
        .andExpect(status().isNotFound());
  }

  @Test
  void collisionMovingTheReservedParentPutsTheInvitationBack() throws Exception {
    final String familyId = createFamily();
    final String bobsId = createInvitation(familyId, "bob@example.com");
    final Invitation before = invitations.findById(new ObjectId(bobsId)).orElseThrow();
    // Another invitation to the new address reserved its row between the checks and the move.
    doReturn(false).when(invitedParents)
        .changeEmail(any(), anyString(), anyString(), anyString(), any());

    mockMvc.perform(changeEmail(bobsId, "robert@example.com", "alice"))
        .andExpect(status().isConflict());

    final Invitation after = invitations.findById(before.id()).orElseThrow();
    assertThat(after.email()).isEqualTo("bob@example.com");
    assertThat(after.token()).isEqualTo(before.token());
    assertThat(after.status()).isEqualTo(before.status());
    assertThat(after.expiresAt()).isEqualTo(before.expiresAt());
    mockMvc.perform(accept("bob", "bob@example.com", before.token())).andExpect(status().isOk());
  }

  @Test
  void signedInInviteeFindsInvitationsToTheirOwnAddressOnly() throws Exception {
    final String familyId = createFamily();
    createInvitation(familyId, "bob@example.com");

    mockMvc.perform(get("/api/coparent/invitations/mine").with(user("bob", "Bob@Example.com")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].familyName", is("Example Family")))
        .andExpect(jsonPath("$[0].invitedBy", is("Alice")))
        .andExpect(jsonPath("$[0].role", is("co-parent")))
        .andExpect(jsonPath("$[0].token").doesNotExist());
    mockMvc.perform(get("/api/coparent/invitations/mine").with(user("carol", "carol@example.com")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(0)));

    mockMvc.perform(accept("bob", "bob@example.com", invitations.findAll().getFirst().token()))
        .andExpect(status().isOk());
    mockMvc.perform(get("/api/coparent/invitations/mine").with(user("bob", "bob@example.com")))
        .andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void joiningWithoutTheLinkNeedsAuth0ToHaveVerifiedTheInvitedAddress() throws Exception {
    final String familyId = createFamily();
    final String invitationId = createInvitation(familyId, "bob@example.com");

    doReturn(null).when(recentSignIn).require(anyString(), any());
    mockMvc.perform(acceptById("bob", invitationId)).andExpect(status().isForbidden());
    doReturn("someone@example.com").when(recentSignIn).require(anyString(), any());
    mockMvc.perform(acceptById("bob", invitationId)).andExpect(status().isForbidden());
    mockMvc.perform(get("/api/coparent/families/{familyId}", familyId)
            .with(user("bob", "bob@example.com")))
        .andExpect(status().isNotFound());

    doReturn("bob@example.com").when(recentSignIn).require(anyString(), any());
    mockMvc.perform(acceptById("bob", invitationId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.family.id", is(familyId)));
    assertThatOneParentWasAdded(familyId);
  }

  @Test
  void acceptNeedsExactlyOneOfLinkOrInvitation() throws Exception {
    final String familyId = createFamily();
    final String invitationId = createInvitation(familyId, "bob@example.com");
    final String token = invitations.findAll().getFirst().token();

    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("bob", "bob@example.com")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"%s\",\"invitationId\":\"%s\"}"
                .formatted(token, invitationId)))
        .andExpect(status().isBadRequest());
    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("bob", "bob@example.com")).contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void invitationRecordsWhoSentItAndResendingRecordsTheResender() throws Exception {
    final String familyId = createFamily();
    createInvitation(familyId, "bob@example.com");

    final Invitation sent = invitations.findAll().getFirst();
    assertThat(sent.invitedBy()).isNotNull();
    mockMvc.perform(post("/api/coparent/invitations/preview")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + sent.token() + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.invitedBy", is("Alice")))
        .andExpect(jsonPath("$.familyName", is("Example Family")));
  }

  private MockHttpServletRequestBuilder acceptById(final String subject, final String id) {
    return post("/api/coparent/invitations/accept")
        .with(user(subject, subject + "@example.com"))
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"invitationId\":\"%s\",\"idToken\":\"fresh\"}".formatted(id));
  }

  private MockHttpServletRequestBuilder changeEmail(
      final String invitationId, final String email, final String subject) {
    return post("/api/coparent/invitations/{id}/email", invitationId)
        .with(user(subject, subject + "@example.com"))
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"email\":\"" + email + "\"}");
  }

  private MockHttpServletRequestBuilder accept(
      final String subject, final String email, final String token) {
    return post("/api/coparent/invitations/accept")
        .with(user(subject, email))
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"token\":\"" + token + "\"}");
  }

  private String invitedParentId(final String familyId) throws Exception {
    final MvcResult listed = mockMvc.perform(get(
            "/api/coparent/families/{familyId}/parents", familyId)
            .param("includeInvited", "true").with(user("alice", "alice@example.com")))
        .andExpect(status().isOk()).andReturn();
    return JsonPath.<List<String>>read(listed.getResponse().getContentAsString(),
        "$[?(@.status=='invited')].id").getFirst();
  }

  private String createFamily() throws Exception {
    mockMvc.perform(get("/api/coparent/me").with(user("alice", "alice@example.com")))
        .andExpect(status().isOk());
    final MvcResult result = mockMvc.perform(post("/api/coparent/families")
            .with(user("alice", "alice@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"name":"Example Family","timeZone":"Europe/London","fullName":"Alice"}
                """))
        .andExpect(status().isCreated()).andReturn();
    return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
  }

  private String createInvitation(final String familyId, final String email) throws Exception {
    final MvcResult result = mockMvc.perform(post(
            "/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice", "alice@example.com"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"role\":\"co-parent\"}"))
        .andExpect(status().isCreated()).andReturn();
    return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
  }

  private void assertThatOneParentWasAdded(final String familyId) throws Exception {
    mockMvc.perform(get("/api/coparent/families/{familyId}/parents", familyId)
            .with(user("alice", "alice@example.com")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(2)));
  }

  private JwtRequestPostProcessor user(final String subject, final String email) {
    return jwt().jwt(token -> token.subject("auth0|" + subject)
        .claim("https://coparents.simonrowe.dev/email", email));
  }
}
