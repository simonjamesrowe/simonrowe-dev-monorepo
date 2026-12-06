package com.simonrowe.coparent;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import com.simonrowe.migration.changeunits.V069CreateCoparentDocuments;
import com.simonrowe.migration.changeunits.V072CreateCoparentContacts;
import com.simonrowe.migration.changeunits.V073CreateCoparentViewers;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * A family with two parents (alice, primary; bob, co-parent), a child with medical notes, and
 * helpers to invite and accept a viewer (grandma). Every row is synthetic.
 */
public final class ViewerTestFamily {

  public static final List<String> COLLECTIONS = List.of(
      V043CreateCoparentCollections.FAMILIES,
      V043CreateCoparentCollections.PARENTS,
      V043CreateCoparentCollections.CHILDREN,
      V043CreateCoparentCollections.INVITATIONS,
      V043CreateCoparentCollections.ONBOARDING,
      V043CreateCoparentCollections.EVENTS,
      V043CreateCoparentCollections.CATEGORIES,
      V043CreateCoparentCollections.SCHEDULE_CHANGES,
      V043CreateCoparentCollections.CONVERSATIONS,
      V043CreateCoparentCollections.AUDITS,
      V069CreateCoparentDocuments.DOCUMENTS,
      V072CreateCoparentContacts.CONTACTS,
      V073CreateCoparentViewers.VIEWERS);

  /** A JPEG's leading bytes and nothing else. Never a real photo. */
  public static final byte[] JPEG = jpeg();

  private final MockMvc mockMvc;
  private final InvitationRepository invitations;

  public final String familyId;
  public final String childId;
  public final String aliceId;
  public final String bobId;

  private ViewerTestFamily(final MockMvc mockMvc, final InvitationRepository invitations,
      final String familyId, final String childId, final String aliceId, final String bobId) {
    this.mockMvc = mockMvc;
    this.invitations = invitations;
    this.familyId = familyId;
    this.childId = childId;
    this.aliceId = aliceId;
    this.bobId = bobId;
  }

  /** Empties every collection the fixture writes. */
  public static void clean(final MongoTemplate mongoTemplate) {
    COLLECTIONS.forEach(collection -> mongoTemplate.getCollection(collection)
        .deleteMany(new Document()));
  }

  /** Builds the family: alice creates it, bob accepts, Robin has medical notes. */
  public static ViewerTestFamily create(final MockMvc mockMvc,
      final InvitationRepository invitations) throws Exception {
    mockMvc.perform(get("/api/coparent/me").with(user("alice"))).andExpect(status().isOk());
    final MvcResult family = mockMvc.perform(post("/api/coparent/families").with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Robin's family\",\"timeZone\":\"Europe/London\"}"))
        .andExpect(status().isCreated()).andReturn();
    final String familyId = JsonPath.read(family.getResponse().getContentAsString(), "$.id");
    mockMvc.perform(post("/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"bob@example.com\",\"role\":\"co-parent\"}"))
        .andExpect(status().isCreated());
    accept(mockMvc, pendingToken(invitations, "bob@example.com"), "bob")
        .andExpect(status().isOk());
    final MvcResult child = mockMvc.perform(post("/api/coparent/families/{familyId}/children",
            familyId).with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"fullName":"Robin","dateOfBirth":"2018-04-03","medicalNotes":"Peanut allergy"}
                """))
        .andExpect(status().isCreated()).andReturn();
    return new ViewerTestFamily(mockMvc, invitations, familyId,
        JsonPath.read(child.getResponse().getContentAsString(), "$.id"),
        parentId(mockMvc, familyId, "alice"), parentId(mockMvc, familyId, "bob"));
  }

  /** Invites {@code who} as a viewer, by {@code inviter}, with the given grants. */
  public ResultActions inviteViewer(final String inviter, final String who,
      final boolean medicalNotes, final boolean sharedDocuments) throws Exception {
    return mockMvc.perform(post("/api/coparent/families/{familyId}/invitations", familyId)
        .with(user(inviter)).contentType(MediaType.APPLICATION_JSON)
        .content("""
            {"email":"%s@example.com","role":"viewer","name":"Pat","relationship":"Grandma",
             "grants":{"medicalNotes":%s,"sharedDocuments":%s}}"""
            .formatted(who, medicalNotes, sharedDocuments)));
  }

  /** Invites and accepts {@code who} as a viewer, by alice. */
  public void addViewer(final String who, final boolean medicalNotes,
      final boolean sharedDocuments) throws Exception {
    inviteViewer("alice", who, medicalNotes, sharedDocuments).andExpect(status().isCreated());
    acceptAs(who).andExpect(status().isOk());
  }

  /** Accepts the pending invitation to {@code who}'s address, signed in as them. */
  public ResultActions acceptAs(final String who) throws Exception {
    return accept(mockMvc, pendingToken(invitations, who + "@example.com"), who);
  }

  /** Adds an event; {@code extra} is appended to the JSON body. */
  public String event(final String who, final String type, final String title,
      final String extra) throws Exception {
    final MvcResult result = mockMvc.perform(post("/api/coparent/families/{familyId}/events",
            familyId).with(user(who)).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"type":"%s","title":"%s","startDate":"2026-12-10T00:00:00Z","allDay":true,
                 "childIds":["%s"]%s}""".formatted(type, title, childId,
                extra.isEmpty() ? "" : "," + extra)))
        .andExpect(status().isCreated()).andReturn();
    return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
  }

  /** Adds a contact and returns its id. */
  public String contact(final String name) throws Exception {
    final MvcResult result = mockMvc.perform(post("/api/coparent/families/{familyId}/contacts",
            familyId).with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"childIds":[],"kind":"SCHOOL","name":"%s","phones":[{"value":"020 7946 0000"}],
                 "emails":[]}""".formatted(name)))
        .andExpect(status().isCreated()).andReturn();
    return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
  }

  /** Uploads a one-page document, shared with viewers or not; returns its id and file id. */
  public String[] document(final String title, final boolean shared) throws Exception {
    final MvcResult result = mockMvc.perform(multipart(
            "/api/coparent/families/{familyId}/documents", familyId)
            .file(new MockMultipartFile("details", "", MediaType.APPLICATION_JSON_VALUE, """
                {"childIds":[],"section":"IDENTITY","title":"%s","datedOn":"2025-08-02",
                 "sharedWithViewers":%s}""".formatted(title, shared)
                .getBytes(StandardCharsets.UTF_8)))
            .file(new MockMultipartFile("files", "a.jpg", "image/jpeg", JPEG))
            .with(user("alice")))
        .andExpect(status().isCreated()).andReturn();
    final String body = result.getResponse().getContentAsString();
    return new String[] {JsonPath.read(body, "$.id"),
        JsonPath.read(body, "$.versions[0].files[0].fileId")};
  }

  /** Archives a contact or document at version 1, by alice. */
  public void archive(final String kind, final String id) throws Exception {
    mockMvc.perform(post("/api/coparent/families/{familyId}/" + kind + "/{id}/archive",
            familyId, id).with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"version\":1}"))
        .andExpect(status().isOk());
  }

  /** Puts a JSON body to a path, as {@code who}. */
  public ResultActions put(final String who, final String path, final String body,
      final Object... variables) throws Exception {
    return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
        .put(path, variables).with(user(who)).contentType(MediaType.APPLICATION_JSON)
        .content(body));
  }

  /** A signed-in caller whose verified email is {@code subject@example.com}. */
  public static JwtRequestPostProcessor user(final String subject) {
    return jwt().jwt(token -> token.subject("auth0|" + subject)
        .claim("https://coparents.simonrowe.dev/email", subject + "@example.com"));
  }

  private static ResultActions accept(final MockMvc mockMvc, final String token,
      final String who) throws Exception {
    return mockMvc.perform(post("/api/coparent/invitations/accept").with(user(who))
        .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
  }

  private static String pendingToken(final InvitationRepository invitations,
      final String email) {
    return invitations.findAll().stream()
        .filter(invitation -> email.equals(invitation.email())
            && "pending".equals(invitation.status()))
        .map(Invitation::token).findFirst().orElseThrow();
  }

  private static String parentId(final MockMvc mockMvc, final String familyId,
      final String who) throws Exception {
    final MvcResult profile = mockMvc.perform(get("/api/coparent/me").with(user(who)))
        .andExpect(status().isOk()).andReturn();
    final List<String> ids = JsonPath.read(profile.getResponse().getContentAsString(),
        "$.profiles[?(@.familyId=='" + familyId + "')].id");
    return ids.getFirst();
  }

  private static byte[] jpeg() {
    final byte[] bytes = new byte[64];
    Arrays.fill(bytes, (byte) 0x11);
    bytes[0] = (byte) 0xFF;
    bytes[1] = (byte) 0xD8;
    bytes[2] = (byte) 0xFF;
    return bytes;
  }
}
