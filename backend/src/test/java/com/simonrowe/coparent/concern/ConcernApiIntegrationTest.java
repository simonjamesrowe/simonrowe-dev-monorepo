package com.simonrowe.coparent.concern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import com.simonrowe.migration.changeunits.V075CreateCoparentConcerns;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.FileSystemUtils;

/** The concerns log end to end: private to its author, corrections kept, files fingerprinted. */
@TestPropertySource(properties = {
    "coparent.enabled=true",
    "coparent.concern-path=build/test-coparent-concerns/"
})
class ConcernApiIntegrationTest extends AbstractIntegrationTest {

  private static final String CONCERNS = "/api/coparent/families/{familyId}/concerns";
  private static final Path STORE = Path.of("build/test-coparent-concerns");
  private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16,
      'J', 'F', 'I', 'F', 0};
  /** An MP3 with an ID3 tag, as a phone's voice memo export starts. */
  private static final byte[] MP3 = {'I', 'D', '3', 4, 0, 0, 0, 0, 0, 0, 1, 2, 3};

  private static final List<String> COLLECTIONS = List.of(
      V043CreateCoparentCollections.FAMILIES,
      V043CreateCoparentCollections.PARENTS,
      V043CreateCoparentCollections.CHILDREN,
      V043CreateCoparentCollections.INVITATIONS,
      V043CreateCoparentCollections.ONBOARDING,
      V043CreateCoparentCollections.AUDITS,
      V075CreateCoparentConcerns.CONCERNS);

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongoTemplate;

  @Autowired
  private InvitationRepository invitations;

  @BeforeEach
  @AfterEach
  void clean() throws IOException {
    COLLECTIONS.forEach(collection -> mongoTemplate.getCollection(collection)
        .deleteMany(new Document()));
    FileSystemUtils.deleteRecursively(STORE);
  }

  @Test
  void anEntryIsSavedWithItsEvidenceFingerprinted() throws Exception {
    final Fixture f = family(true);
    final MvcResult created = create(f, "alice", details(f, "Left at home on her own"),
        new MockMultipartFile("files", "call-log.jpg", "image/jpeg", JPEG),
        new MockMultipartFile("files", "../voicemail.mp3", "audio/mpeg", MP3))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.content.title", is("Left at home on her own")))
        .andExpect(jsonPath("$.content.occurredTime", is("16:00")))
        .andExpect(jsonPath("$.content.timeApproximate", is(true)))
        .andExpect(jsonPath("$.content.custodyParentId", is(f.bobId())))
        .andExpect(jsonPath("$.evidence", hasSize(2)))
        .andExpect(jsonPath("$.evidence[0].mimeType", is("image/jpeg")))
        .andExpect(jsonPath("$.evidence[0].sha256", is(ConcernService.sha256(JPEG))))
        .andExpect(jsonPath("$.evidence[1].mimeType", is("audio/mpeg")))
        .andExpect(jsonPath("$.evidence[1].fileName", is("voicemail.mp3")))
        .andExpect(jsonPath("$.recordedAt").isNotEmpty())
        .andExpect(jsonPath("$.version", is(1)))
        .andReturn();
    final String id = id(created);
    final String fileId = JsonPath.read(created.getResponse().getContentAsString(),
        "$.evidence[1].id");

    mockMvc.perform(get(CONCERNS + "/{id}/evidence/{fileId}", f.familyId(), id, fileId)
            .with(user("alice")))
        .andExpect(status().isOk())
        .andExpect(header().string("Content-Type", "audio/mpeg"))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("Content-Security-Policy", "sandbox"))
        .andExpect(header().string("Cache-Control", "private, no-store"))
        .andExpect(content().bytes(MP3));
    try (var files = Files.walk(STORE)) {
      assertThat(files.filter(Files::isRegularFile).toList()).hasSize(2);
    }
  }

  /**
   * The other parent, a co-parent with every parent permission, can find nothing: not the
   * list, not the entry, not a file, and cannot change any of it. The family's audit log is
   * not told either.
   */
  @Test
  void theOtherParentCannotSeeOrTouchAnything() throws Exception {
    final Fixture f = family(true);
    final MvcResult created = create(f, "alice", details(f, "Missed handover"),
        new MockMultipartFile("files", "a.jpg", "image/jpeg", JPEG))
        .andExpect(status().isCreated()).andReturn();
    final String id = id(created);
    final String fileId = JsonPath.read(created.getResponse().getContentAsString(),
        "$.evidence[0].id");

    mockMvc.perform(get(CONCERNS, f.familyId()).with(user("bob")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(0)));
    mockMvc.perform(get(CONCERNS + "/{id}", f.familyId(), id).with(user("bob")))
        .andExpect(status().isNotFound());
    mockMvc.perform(get(CONCERNS + "/{id}/evidence/{fileId}", f.familyId(), id, fileId)
            .with(user("bob")))
        .andExpect(status().isNotFound());
    mockMvc.perform(put(CONCERNS + "/{id}", f.familyId(), id).with(user("bob"))
            .contentType(MediaType.APPLICATION_JSON)
            .content(withVersion(details(f, "Rewritten"), 1)))
        .andExpect(status().isNotFound());
    mockMvc.perform(delete(CONCERNS + "/{id}", f.familyId(), id).param("version", "1")
            .with(user("bob")))
        .andExpect(status().isNotFound());
    mockMvc.perform(get(CONCERNS + "/{id}", f.familyId(), id).with(user("mallory")))
        .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(403, 404));

    mockMvc.perform(get(CONCERNS + "/{id}", f.familyId(), id).with(user("alice")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.title", is("Missed handover")))
        .andExpect(jsonPath("$.version", is(1)));
    assertThat(mongoTemplate.getCollection(V043CreateCoparentCollections.AUDITS)
        .countDocuments(new Document("entityType", "concern"))).isZero();
  }

  @Test
  void correctionKeepsTheEarlierWordsAndTheRecordedTime() throws Exception {
    final Fixture f = family(true);
    final MvcResult created = create(f, "alice", details(f, "First wording"))
        .andExpect(status().isCreated()).andReturn();
    final String id = id(created);
    final String recordedAt = JsonPath.read(created.getResponse().getContentAsString(),
        "$.recordedAt");

    mockMvc.perform(put(CONCERNS + "/{id}", f.familyId(), id).with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content(withVersion(details(f, "Second wording"), 1)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.title", is("Second wording")))
        .andExpect(jsonPath("$.revisionCount", is(1)))
        .andExpect(jsonPath("$.revisions[0].content.title", is("First wording")))
        .andExpect(jsonPath("$.revisions[0].replacedAt").isNotEmpty())
        .andExpect(jsonPath("$.recordedAt", is(recordedAt)))
        .andExpect(jsonPath("$.version", is(2)));

    // Looking at version 1 after the correction loses, rather than overwriting it.
    mockMvc.perform(put(CONCERNS + "/{id}", f.familyId(), id).with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content(withVersion(details(f, "Stale wording"), 1)))
        .andExpect(status().isConflict());
    mockMvc.perform(get(CONCERNS, f.familyId()).with(user("alice")))
        .andExpect(jsonPath("$[0].content.title", is("Second wording")))
        .andExpect(jsonPath("$[0].revisionCount", is(1)))
        .andExpect(jsonPath("$[0].revisions").doesNotExist());
  }

  @Test
  void removingHidesWithoutDeleting() throws Exception {
    final Fixture f = family(true);
    final MvcResult created = create(f, "alice", details(f, "Something"),
        new MockMultipartFile("files", "a.jpg", "image/jpeg", JPEG))
        .andExpect(status().isCreated()).andReturn();
    final String id = id(created);
    final String fileId = JsonPath.read(created.getResponse().getContentAsString(),
        "$.evidence[0].id");

    mockMvc.perform(delete(CONCERNS + "/{id}/evidence/{fileId}", f.familyId(), id, fileId)
            .param("version", "1").with(user("alice")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.evidence[0].removedAt").isNotEmpty())
        .andExpect(jsonPath("$.version", is(2)));
    mockMvc.perform(get(CONCERNS + "/{id}/evidence/{fileId}", f.familyId(), id, fileId)
            .with(user("alice")))
        .andExpect(status().isNotFound());
    mockMvc.perform(delete(CONCERNS + "/{id}", f.familyId(), id).param("version", "2")
            .with(user("alice")))
        .andExpect(status().isNoContent());
    mockMvc.perform(get(CONCERNS, f.familyId()).with(user("alice")))
        .andExpect(jsonPath("$", hasSize(0)));

    assertThat(mongoTemplate.getCollection(V075CreateCoparentConcerns.CONCERNS)
        .countDocuments()).isEqualTo(1);
    try (var files = Files.walk(STORE)) {
      assertThat(files.filter(Files::isRegularFile).toList()).hasSize(1);
    }
  }

  @Test
  void evidenceCanBeAddedLaterAndOnlyKnownKindsAreKept() throws Exception {
    final Fixture f = family(false);
    final String id = id(create(f, "alice", details(f, "Something"))
        .andExpect(status().isCreated()).andReturn());

    mockMvc.perform(multipart(CONCERNS + "/{id}/evidence", f.familyId(), id)
            .file(new MockMultipartFile("files", "page.html", "image/jpeg",
                "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)))
            .param("version", "1")
            .with(user("alice")))
        .andExpect(status().isBadRequest());
    mockMvc.perform(multipart(CONCERNS + "/{id}/evidence", f.familyId(), id)
            .file(new MockMultipartFile("files", "memo.mp3", "audio/mpeg", MP3))
            .param("version", "1")
            .with(user("alice")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.evidence", hasSize(1)))
        .andExpect(jsonPath("$.version", is(2)));
  }

  /** Custody usually starts before the co-parent joins, so an invited one can be named. */
  @Test
  void theInvitedCoParentCanBeNamedAsHavingTheChildren() throws Exception {
    final Fixture f = family(false);
    create(f, "alice", details(f, "Before she joined"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.content.custodyParentId", is(f.bobId())));
  }

  @Test
  void futureDayOrAnotherFamilysChildIsRefused() throws Exception {
    final Fixture f = family(true);
    create(f, "alice", details(f, "Tomorrow").replace("2026-12-13", "2099-01-01"))
        .andExpect(status().isBadRequest());
    create(f, "alice", details(f, "Nobody").replace(f.childId(), "65f000000000000000000000"))
        .andExpect(status().isBadRequest());
  }

  // ---- fixtures ----------------------------------------------------------------------------

  private String details(final Fixture f, final String title) {
    return """
        {"occurredOn":"2026-12-13","occurredTime":"16:00","timeApproximate":true,
         "childIds":["%s"],"category":"SUPERVISION_SAFETY","custodyParentId":"%s",
         "source":"CHILD_TOLD","title":"%s","whatHappened":"She phoned me from home.",
         "childWords":"I'm on my own and I'm scared"}
        """.formatted(f.childId(), f.bobId(), title);
  }

  private static String withVersion(final String json, final int version) {
    final String trimmed = json.strip();
    return trimmed.substring(0, trimmed.lastIndexOf('}')) + ",\"version\":" + version + "}";
  }

  private ResultActions create(final Fixture f, final String who, final String json,
      final MockMultipartFile... files) throws Exception {
    final var request = multipart(CONCERNS, f.familyId())
        .part(new MockPart("details", json.getBytes(StandardCharsets.UTF_8)));
    for (final MockMultipartFile file : files) {
      request.file(file);
    }
    return mockMvc.perform(request.with(user(who)));
  }

  private static String id(final MvcResult result) throws Exception {
    return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
  }

  private Fixture family(final boolean bobJoins) throws Exception {
    mockMvc.perform(get("/api/coparent/me").with(user("alice"))).andExpect(status().isOk());
    final MvcResult family = mockMvc.perform(post("/api/coparent/families").with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"name":"Example Family","timeZone":"Europe/London","fullName":"Alice Example"}
                """))
        .andExpect(status().isCreated()).andReturn();
    final String familyId = JsonPath.read(family.getResponse().getContentAsString(), "$.id");
    mockMvc.perform(post("/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"bob@example.com\",\"role\":\"co-parent\"}"))
        .andExpect(status().isCreated());
    if (bobJoins) {
      final Invitation invitation = invitations.findAll().getFirst();
      mockMvc.perform(post("/api/coparent/invitations/accept").with(user("bob"))
              .contentType(MediaType.APPLICATION_JSON)
              .content("{\"token\":\"" + invitation.token() + "\"}"))
          .andExpect(status().isOk());
    }
    final MvcResult parents = mockMvc.perform(get("/api/coparent/families/{familyId}/parents",
            familyId).param("includeInvited", "true").with(user("alice")))
        .andExpect(status().isOk()).andReturn();
    final List<String> bob = JsonPath.read(parents.getResponse().getContentAsString(),
        "$[?(@.email=='bob@example.com')].id");
    final MvcResult child = mockMvc.perform(post("/api/coparent/families/{familyId}/children",
            familyId).with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"fullName\":\"Robin\",\"dateOfBirth\":\"2018-04-03\"}"))
        .andExpect(status().isCreated()).andReturn();
    return new Fixture(familyId, JsonPath.read(child.getResponse().getContentAsString(), "$.id"),
        bob.getFirst());
  }

  private JwtRequestPostProcessor user(final String subject) {
    return jwt().jwt(token -> token.subject("auth0|" + subject)
        .claim("https://coparents.simonrowe.dev/email", subject + "@example.com"));
  }

  private record Fixture(String familyId, String childId, String bobId) {
  }
}
