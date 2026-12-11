package com.simonrowe.coparent.invitation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.coparent.model.Family;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.passkey.PasskeyException;
import com.simonrowe.coparent.passkey.RecentSignIn;
import com.simonrowe.coparent.persistence.FamilyRepository;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Joining with the passkey lock on, as in production. On 2026-12-09 an invitee could not join
 * because accepting sat behind the lock and her browser could not add a passkey. Accepting is
 * now outside it and asks for a fresh sign-in instead; everything else is still locked.
 *
 * <p>Same properties and mock as {@code PasskeyLockIntegrationTest}, so the two share one Spring
 * context.
 */
@TestPropertySource(properties = {
    "coparent.enabled=true",
    "coparent.passkey.required=true",
    "coparent.app-url=http://localhost:5173"})
class InvitationJoinLockIntegrationTest extends AbstractIntegrationTest {

  private static final List<String> COLLECTIONS = List.of(
      V043CreateCoparentCollections.FAMILIES,
      V043CreateCoparentCollections.PARENTS,
      V043CreateCoparentCollections.INVITATIONS,
      V043CreateCoparentCollections.AUDITS);

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongo;

  @Autowired
  private FamilyRepository families;

  @Autowired
  private ParentRepository parents;

  @Autowired
  private InvitationRepository invitations;

  @MockitoBean
  private RecentSignIn recentSignIn;

  private Family family;
  private Invitation invitation;

  @BeforeEach
  void familyWithInvitation() {
    clean();
    final Instant now = Instant.now();
    final ObjectId familyId = new ObjectId();
    final Parent simon = parents.save(new Parent(null, "auth0|simon", familyId, "Simon Rowe",
        "simon@example.com", "primary", "active", null, null, now, now, now));
    invitation = invitations.save(new Invitation(null, familyId, "kate@example.com",
        "co-parent", "pending", UUID.randomUUID().toString(), now,
        now.plus(7, ChronoUnit.DAYS), null, null, null, null, now, now, simon.id()));
    family = families.save(new Family(familyId, "Rowe family", "Europe/London",
        List.of(simon.id()), List.of(), List.of(invitation.id()), null, now, now));
  }

  @AfterEach
  void clean() {
    COLLECTIONS.forEach(name -> mongo.getCollection(name).deleteMany(new Document()));
  }

  @Test
  void previewNeedsNoSignInAndSaysWhoInvitedWhom() throws Exception {
    mockMvc.perform(post("/api/coparent/invitations/preview")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + invitation.token() + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status", is("pending")))
        .andExpect(jsonPath("$.familyName", is("Rowe family")))
        .andExpect(jsonPath("$.invitedBy", is("Simon Rowe")))
        .andExpect(jsonPath("$.role", is("co-parent")))
        .andExpect(jsonPath("$.email", is("kate@example.com")))
        .andExpect(jsonPath("$.token").doesNotExist());

    mockMvc.perform(post("/api/coparent/invitations/preview")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + UUID.randomUUID() + "\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message", is("This invitation link no longer works")));
  }

  @Test
  void previewOfSupersededLinkIsNotFoundAndOfExpiredOneSaysExpired() throws Exception {
    final String old = invitation.token();
    invitations.save(new Invitation(invitation.id(), invitation.familyId(), invitation.email(),
        invitation.role(), "pending", UUID.randomUUID().toString(), invitation.sentAt(),
        Instant.now().minusSeconds(1), null, null, null, null, invitation.createdAt(),
        Instant.now(), invitation.invitedBy()));
    mockMvc.perform(post("/api/coparent/invitations/preview")
            .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + old + "\"}"))
        .andExpect(status().isNotFound());

    final String current = invitations.findById(invitation.id()).orElseThrow().token();
    mockMvc.perform(post("/api/coparent/invitations/preview")
            .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + current + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status", is("expired")));
  }

  @Test
  void freshlySignedInInviteeJoinsBeforeAddingPasskeyAndEverythingElseStaysLocked()
      throws Exception {
    mockMvc.perform(post("/api/coparent/invitations/accept").with(kate())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"%s\",\"idToken\":\"fresh\"}".formatted(invitation.token())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.family.name", is("Rowe family")));

    assertThat(parents.findByFamilyIdAndAuth0IdAndStatus(family.id(), "auth0|kate", "active"))
        .isPresent();
    mockMvc.perform(get("/api/coparent/families/{id}", family.id().toHexString()).with(kate()))
        .andExpect(status().is(HttpStatus.LOCKED.value()));
  }

  @Test
  void staleSignInWithNoUnlockCannotJoin() throws Exception {
    doThrow(new PasskeyException(HttpStatus.FORBIDDEN, PasskeyException.SIGN_IN_AGAIN, "again"))
        .when(recentSignIn).require(eq("auth0|kate"), any());

    mockMvc.perform(post("/api/coparent/invitations/accept").with(kate())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"%s\",\"idToken\":\"old\"}".formatted(invitation.token())))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code", is("sign_in_again")));

    assertThat(invitations.findById(invitation.id()).orElseThrow().status()).isEqualTo("pending");
    assertThat(parents.findByFamilyIdAndAuth0IdAndStatus(family.id(), "auth0|kate", "active"))
        .isEmpty();
  }

  @Test
  void ownInvitationsAreStillBehindTheLock() throws Exception {
    mockMvc.perform(get("/api/coparent/invitations/mine").with(kate()))
        .andExpect(status().is(HttpStatus.LOCKED.value()));
  }

  private static JwtRequestPostProcessor kate() {
    return jwt().jwt(token -> token.subject("auth0|kate")
        .claim("https://coparents.simonrowe.dev/email", "kate@example.com"));
  }
}
