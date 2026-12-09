package com.simonrowe.coparent.passkey;

import static com.simonrowe.coparent.ViewerTestFamily.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.migration.changeunits.V074CreateCoparentPasskeys;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The passkey lock end to end, with a software passkey signing real WebAuthn answers: nothing
 * in CoParent answers until the person unlocks, adding a passkey needs a recent sign-in, and no
 * answer, token or passkey works for anyone but its owner, or twice.
 */
@TestPropertySource(properties = {
    "coparent.enabled=true",
    "coparent.passkey.required=true",
    "coparent.app-url=http://localhost:5173"})
class PasskeyLockIntegrationTest extends AbstractIntegrationTest {

  private static final String ORIGIN = "http://localhost:5173";
  private static final String GUARDED = "/api/coparent/families";
  private static final ObjectMapper JSON = new ObjectMapper();

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongo;

  @MockitoBean
  private RecentSignIn recentSignIn;

  @BeforeEach
  @AfterEach
  void clean() {
    V074CreateCoparentPasskeys.createIndexes(mongo);
    mongo.remove(new org.springframework.data.mongodb.core.query.Query(),
        V074CreateCoparentPasskeys.PASSKEYS);
    mongo.remove(new org.springframework.data.mongodb.core.query.Query(),
        V074CreateCoparentPasskeys.CHALLENGES);
    mongo.remove(new org.springframework.data.mongodb.core.query.Query(),
        V074CreateCoparentPasskeys.UNLOCKS);
  }

  @Test
  void nothingAnswersUntilPersonHasAddedPasskeyAndUnlocked() throws Exception {
    mockMvc.perform(get(GUARDED).with(user("alice")))
        .andExpect(status().is(HttpStatus.LOCKED.value()))
        .andExpect(jsonPath("$.code").value("coparent_locked"));
    mockMvc.perform(get(PasskeyController.PATH + "/status").with(user("alice")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.required").value(true))
        .andExpect(jsonPath("$.enrolled").value(false));
  }

  @Test
  void addingPasskeyUnlocksAndLaterUnlocksUseIt() throws Exception {
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    final String first = register("alice", phone);

    guarded("alice", first).andExpect(status().isOk());
    mockMvc.perform(get(GUARDED).with(user("alice"))).andExpect(status().is(423));
    mockMvc.perform(get(PasskeyController.PATH + "/status").with(user("alice")))
        .andExpect(jsonPath("$.enrolled").value(true));

    final String second = unlock("alice", phone);
    guarded("alice", second).andExpect(status().isOk());

    mockMvc.perform(delete(PasskeyController.PATH + "/unlock").with(user("alice"))
            .header(PasskeyController.UNLOCK_HEADER, second))
        .andExpect(status().isNoContent());
    guarded("alice", second).andExpect(status().is(423));
    guarded("alice", first).andExpect(status().isOk());
  }

  @Test
  void addingPasskeyNeedsRecentSignIn() throws Exception {
    doThrow(new PasskeyException(HttpStatus.FORBIDDEN, PasskeyException.SIGN_IN_AGAIN, "again"))
        .when(recentSignIn).require(anyString(), any());

    mockMvc.perform(post(PasskeyController.PATH + "/registration/options").with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON).content("{\"idToken\":\"old\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("sign_in_again"));
    assertThat(mongo.count(new org.springframework.data.mongodb.core.query.Query(),
        V074CreateCoparentPasskeys.CHALLENGES)).isZero();
  }

  @Test
  void answerCannotBeUsedTwice() throws Exception {
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    register("alice", phone);

    final String ceremony = start("alice", "/unlock/options");
    final String answer = answer(ceremony, phone.get(ceremony));
    finish("alice", "/unlock", answer).andExpect(status().isOk());
    finish("alice", "/unlock", answer)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("passkey_failed"));
  }

  @Test
  void unlocksAndPasskeysBelongToOnePerson() throws Exception {
    final SoftwareAuthenticator alicePhone = new SoftwareAuthenticator(ORIGIN);
    final String aliceToken = register("alice", alicePhone);

    guarded("bob", aliceToken).andExpect(status().is(423));
    mockMvc.perform(post(PasskeyController.PATH + "/unlock/options").with(user("bob")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("no_passkey"));

    register("bob", new SoftwareAuthenticator(ORIGIN));
    final String bobCeremony = start("bob", "/unlock/options");
    finish("bob", "/unlock", answer(bobCeremony, alicePhone.get(bobCeremony)))
        .andExpect(status().isBadRequest());

    final String aliceCeremony = start("alice", "/unlock/options");
    finish("bob", "/unlock", answer(aliceCeremony, alicePhone.get(aliceCeremony)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void touchingThePhoneWithoutFaceIdOrPinDoesNotUnlock() throws Exception {
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    register("alice", phone);
    phone.verifyUser = false;

    final String ceremony = start("alice", "/unlock/options");
    finish("alice", "/unlock", answer(ceremony, phone.get(ceremony)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void passkeyMadeForAnotherSiteIsRefused() throws Exception {
    final SoftwareAuthenticator phishing = new SoftwareAuthenticator("https://coparents.example");
    final String ceremony = start("alice", "/registration/options");
    finish("alice", "/registration", answer(ceremony, phishing.create(ceremony)))
        .andExpect(status().isBadRequest());
    mockMvc.perform(get(PasskeyController.PATH + "/status").with(user("alice")))
        .andExpect(jsonPath("$.enrolled").value(false));
  }

  @Test
  void serverKeepsOnlyHashOfUnlock() throws Exception {
    final String token = register("alice", new SoftwareAuthenticator(ORIGIN));

    final Document session = mongo.findOne(new org.springframework.data.mongodb.core.query.Query(),
        Document.class, V074CreateCoparentPasskeys.UNLOCKS);
    assertThat(session).isNotNull();
    assertThat(session.getString("_id")).isEqualTo(PasskeyService.hash(token))
        .isNotEqualTo(token);
    assertThat(session.toJson()).doesNotContain(token);
  }

  @Test
  void passkeyAloneSignsInWithNoAuth0Token() throws Exception {
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    register("alice", phone);

    final String session = signIn(phone);

    // No Authorization header at all: the passkey's session is the whole sign-in.
    mockMvc.perform(get(GUARDED).header(PasskeyController.UNLOCK_HEADER, session))
        .andExpect(status().isOk());
    mockMvc.perform(get(PasskeyController.PATH + "/status")
            .header(PasskeyController.UNLOCK_HEADER, session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enrolled").value(true));
    // The verified email recorded when the passkey was added is the session's email.
    final Document unlock = mongo.findOne(
        new org.springframework.data.mongodb.core.query.Query(
            org.springframework.data.mongodb.core.query.Criteria.where("_id")
                .is(PasskeyService.hash(session))),
        Document.class, V074CreateCoparentPasskeys.UNLOCKS);
    assertThat(unlock).isNotNull();
    assertThat(unlock.getString("subject")).isEqualTo("auth0|alice");
    assertThat(unlock.getString("email")).isEqualTo("alice@example.com");
  }

  @Test
  void passkeySessionTakesVerifiedEmailFromSignInWhenAccessTokenHasNone() throws Exception {
    when(recentSignIn.require(anyString(), any())).thenReturn("carol@example.com");
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    // An Auth0 access token without CoParent's email claim, as Auth0 issues for some clients.
    final String ceremony = mockMvc.perform(post(PasskeyController.PATH + "/registration/options")
            .with(jwt().jwt(token -> token.subject("auth0|carol")))
            .contentType(MediaType.APPLICATION_JSON).content("{\"idToken\":\"fresh\"}"))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    mockMvc.perform(post(PasskeyController.PATH + "/registration")
            .with(jwt().jwt(token -> token.subject("auth0|carol")))
            .contentType(MediaType.APPLICATION_JSON)
            .content(answer(ceremony, phone.create(ceremony))))
        .andExpect(status().isOk());

    final String session = signIn(phone);

    // /me needs the verified email; without it the session was refused and the app looped.
    mockMvc.perform(get("/api/coparent/me").header(PasskeyController.UNLOCK_HEADER, session))
        .andExpect(status().isOk());
  }

  @Test
  void withoutLiveSessionNothingIsSignedIn() throws Exception {
    mockMvc.perform(get(GUARDED)).andExpect(status().isUnauthorized());
    mockMvc.perform(get(GUARDED).header(PasskeyController.UNLOCK_HEADER, "made-up"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void passkeySessionIsForCoparentOnly() throws Exception {
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    register("alice", phone);
    final String session = signIn(phone);

    mockMvc.perform(put("/api/favourites/ARTICLE/anything")
            .header(PasskeyController.UNLOCK_HEADER, session))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void signInAnswerCannotBeUsedTwice() throws Exception {
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    register("alice", phone);

    final String ceremony = startSignIn();
    final String answer = answer(ceremony, phone.get(ceremony));
    signInWith(answer).andExpect(status().isOk());
    signInWith(answer)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("passkey_failed"));
  }

  @Test
  void signingInNeedsFaceIdOrPin() throws Exception {
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    register("alice", phone);
    phone.verifyUser = false;

    final String ceremony = startSignIn();
    signInWith(answer(ceremony, phone.get(ceremony))).andExpect(status().isBadRequest());
  }

  @Test
  void passkeyNobodyAddedCannotSignIn() throws Exception {
    final SoftwareAuthenticator stranger = new SoftwareAuthenticator(ORIGIN);
    stranger.create(start("mallory", "/registration/options"));

    final String ceremony = startSignIn();
    signInWith(answer(ceremony, stranger.get(ceremony))).andExpect(status().isBadRequest());
  }

  @Test
  void lockingEndsPasskeySession() throws Exception {
    final SoftwareAuthenticator phone = new SoftwareAuthenticator(ORIGIN);
    register("alice", phone);
    final String session = signIn(phone);

    mockMvc.perform(delete(PasskeyController.PATH + "/unlock")
            .header(PasskeyController.UNLOCK_HEADER, session))
        .andExpect(status().isNoContent());
    mockMvc.perform(get(GUARDED).header(PasskeyController.UNLOCK_HEADER, session))
        .andExpect(status().isUnauthorized());
  }

  private String signIn(final SoftwareAuthenticator phone) throws Exception {
    final String ceremony = startSignIn();
    return token(signInWith(answer(ceremony, phone.get(ceremony))).andExpect(status().isOk()));
  }

  private String startSignIn() throws Exception {
    return mockMvc.perform(post(PasskeyController.PATH + "/sign-in/options"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
  }

  private ResultActions signInWith(final String body) throws Exception {
    return mockMvc.perform(post(PasskeyController.PATH + "/sign-in")
        .contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private String register(final String who, final SoftwareAuthenticator phone) throws Exception {
    final String ceremony = start(who, "/registration/options");
    return token(finish(who, "/registration", answer(ceremony, phone.create(ceremony)))
        .andExpect(status().isOk()));
  }

  private String unlock(final String who, final SoftwareAuthenticator phone) throws Exception {
    final String ceremony = start(who, "/unlock/options");
    return token(finish(who, "/unlock", answer(ceremony, phone.get(ceremony)))
        .andExpect(status().isOk()));
  }

  private String start(final String who, final String path) throws Exception {
    return mockMvc.perform(post(PasskeyController.PATH + path).with(user(who))
            .contentType(MediaType.APPLICATION_JSON).content("{\"idToken\":\"fresh\"}"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
  }

  private ResultActions finish(final String who, final String path, final String body)
      throws Exception {
    return mockMvc.perform(post(PasskeyController.PATH + path).with(user(who))
        .contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private ResultActions guarded(final String who, final String token) throws Exception {
    return mockMvc.perform(get(GUARDED).with(user(who))
        .header(PasskeyController.UNLOCK_HEADER, token));
  }

  private static String answer(final String ceremony, final String credential) throws Exception {
    return JSON.writeValueAsString(Map.of(
        "requestId", JSON.readTree(ceremony).path("requestId").asText(),
        "credential", credential));
  }

  private static String token(final ResultActions result) throws Exception {
    return JSON.readTree(result.andReturn().getResponse().getContentAsString())
        .path("unlockToken").asText();
  }
}
