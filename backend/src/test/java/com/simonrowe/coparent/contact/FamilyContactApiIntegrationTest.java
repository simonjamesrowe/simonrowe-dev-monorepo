package com.simonrowe.coparent.contact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import com.simonrowe.migration.changeunits.V072CreateCoparentContacts;
import java.util.List;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** The contacts API end to end: shared by both parents, guarded writes, archive not delete. */
@TestPropertySource(properties = "coparent.enabled=true")
class FamilyContactApiIntegrationTest extends AbstractIntegrationTest {

  private static final String CONTACTS = "/api/coparent/families/{familyId}/contacts";

  private static final List<String> COLLECTIONS = List.of(
      V043CreateCoparentCollections.FAMILIES,
      V043CreateCoparentCollections.PARENTS,
      V043CreateCoparentCollections.CHILDREN,
      V043CreateCoparentCollections.INVITATIONS,
      V043CreateCoparentCollections.ONBOARDING,
      V043CreateCoparentCollections.AUDITS,
      V072CreateCoparentContacts.CONTACTS);

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongoTemplate;

  @Autowired
  private InvitationRepository invitations;

  @BeforeEach
  @AfterEach
  void clean() {
    COLLECTIONS.forEach(collection -> mongoTemplate.getCollection(collection)
        .deleteMany(new Document()));
  }

  @Test
  void createsListsAndShowsHistoryToBothParents() throws Exception {
    final Fixture f = family(true);
    final String id = id(create(f, "alice", """
        {"childIds":["%s"],"kind":"ACTIVITY","name":"  Coach Dave ",
         "organisation":"Hilly Fields FC","role":"Under 9s coach",
         "phones":[{"label":"Mobile","value":"07700 900123"},{"label":null,"value":" "}],
         "emails":[{"label":null,"value":"dave@club.example"}],
         "website":"club.example/under-9s","note":"Training Saturdays"}"""
        .formatted(f.childId()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name", is("Coach Dave")))
        .andExpect(jsonPath("$.kind", is("ACTIVITY")))
        .andExpect(jsonPath("$.childIds", contains(f.childId())))
        .andExpect(jsonPath("$.phones", hasSize(1)))
        .andExpect(jsonPath("$.phones[0].label", is("Mobile")))
        .andExpect(jsonPath("$.phones[0].value", is("07700 900123")))
        .andExpect(jsonPath("$.emails[0].value", is("dave@club.example")))
        .andExpect(jsonPath("$.website", is("https://club.example/under-9s")))
        .andExpect(jsonPath("$.address", nullValue()))
        .andExpect(jsonPath("$.createdBy", is(f.aliceId())))
        .andExpect(jsonPath("$.version", is(1)))
        .andExpect(jsonPath("$.history").doesNotExist())
        .andReturn());

    mockMvc.perform(get(CONTACTS, f.familyId()).with(user("bob")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id", is(id)));
    mockMvc.perform(get(CONTACTS + "/{id}", f.familyId(), id).with(user("bob")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.history", hasSize(1)))
        .andExpect(jsonPath("$.history[0].action", is("CREATED")))
        .andExpect(jsonPath("$.history[0].parentId", is(f.aliceId())));
  }

  @Test
  void listsByKindThenNameIgnoringCase() throws Exception {
    final Fixture f = family(false);
    create(f, "alice", contact("OTHER", "Zed")).andExpect(status().isCreated());
    create(f, "alice", contact("HEALTH", "dentist")).andExpect(status().isCreated());
    create(f, "alice", contact("SCHOOL", "Office")).andExpect(status().isCreated());
    create(f, "alice", contact("HEALTH", "Clinic")).andExpect(status().isCreated());

    mockMvc.perform(get(CONTACTS, f.familyId()).with(user("alice")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].name", contains("Office", "Clinic", "dentist", "Zed")));
  }

  @Test
  void eitherParentEditsAtTheVersionTheyWereLookingAt() throws Exception {
    final Fixture f = family(true);
    final String id = id(create(f, "alice", contact("CHILDCARE", "Sam the childminder"))
        .andExpect(status().isCreated()).andReturn());

    edit(f, "bob", id, """
        {"childIds":[],"kind":"CHILDCARE","name":"Sam Jones","role":"Childminder",
         "phones":[{"label":"Home","value":"020 7946 0000"}],"emails":[],
         "address":"1 Example Road\\nLondon","version":1}""")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version", is(2)))
        .andExpect(jsonPath("$.name", is("Sam Jones")))
        .andExpect(jsonPath("$.address", is("1 Example Road\nLondon")))
        .andExpect(jsonPath("$.phones[0].label", is("Home")));

    edit(f, "alice", id, withVersion(contact("CHILDCARE", "Stale"), 1))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message", containsString("has changed")));
    edit(f, "alice", id, contact("CHILDCARE", "No version"))
        .andExpect(status().isBadRequest());
    mockMvc.perform(get(CONTACTS + "/{id}", f.familyId(), id).with(user("alice")))
        .andExpect(jsonPath("$.history[*].action", contains("CREATED", "EDITED")))
        .andExpect(jsonPath("$.history[1].parentId", is(f.bobId())));
  }

  @Test
  void archivingHidesAndRestoringBringsBackAndNeitherDeletes() throws Exception {
    final Fixture f = family(true);
    final String id = id(create(f, "alice", contact("TUTORING", "Maths tutor"))
        .andExpect(status().isCreated()).andReturn());

    mockMvc.perform(post(CONTACTS + "/{id}/archive", f.familyId(), id).with(user("bob"))
            .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.archivedAt", notNullValue()))
        .andExpect(jsonPath("$.archivedBy", is(f.bobId())));
    mockMvc.perform(get(CONTACTS, f.familyId()).with(user("alice")))
        .andExpect(jsonPath("$", hasSize(0)));
    mockMvc.perform(get(CONTACTS, f.familyId()).param("archived", "true").with(user("alice")))
        .andExpect(jsonPath("$", hasSize(1)));
    edit(f, "alice", id, withVersion(contact("TUTORING", "Edited"), 2))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message", containsString("Restore")));

    mockMvc.perform(post(CONTACTS + "/{id}/restore", f.familyId(), id).with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON).content("{\"version\":2}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.archivedAt", nullValue()))
        .andExpect(jsonPath("$.version", is(3)));
    mockMvc.perform(get(CONTACTS, f.familyId()).with(user("bob")))
        .andExpect(jsonPath("$", hasSize(1)));
  }

  @Test
  void worksBeforeTheCoParentHasJoined() throws Exception {
    final Fixture f = family(false);
    create(f, "alice", contact("HEALTH", "GP surgery")).andExpect(status().isCreated());
  }

  @Test
  void refusesContactsTheFormWouldRefuse() throws Exception {
    final Fixture f = family(false);
    create(f, "alice", """
        {"kind":"SCHOOL","name":"Office","phones":[],"emails":[]}""")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("phone number, email, address")));
    create(f, "alice", """
        {"kind":"SCHOOL","name":" ","phones":[{"value":"0123"}]}""")
        .andExpect(status().isBadRequest());
    create(f, "alice", """
        {"name":"Office","phones":[{"value":"0123"}]}""")
        .andExpect(status().isBadRequest());
    create(f, "alice", """
        {"kind":"SCHOOL","name":"Office","phones":[{"value":"call 0123"}]}""")
        .andExpect(status().isBadRequest());
    create(f, "alice", """
        {"kind":"SCHOOL","name":"Office","emails":[{"value":"office at school"}]}""")
        .andExpect(status().isBadRequest());
    create(f, "alice", """
        {"kind":"SCHOOL","name":"Office","website":"javascript:alert(1)"}""")
        .andExpect(status().isBadRequest());
    create(f, "alice", """
        {"kind":"SCHOOL","name":"Office","website":"https://user@school.example"}""")
        .andExpect(status().isBadRequest());
    create(f, "alice", """
        {"childIds":["%s"],"kind":"SCHOOL","name":"Office","phones":[{"value":"0123"}]}"""
        .formatted(new org.bson.types.ObjectId().toHexString()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void auditRecordsNameTheKindButNeverTheContactsDetails() throws Exception {
    final Fixture f = family(false);
    create(f, "alice", """
        {"kind":"HEALTH","name":"Dr Example","phones":[{"value":"07700 900456"}],
         "emails":[{"value":"dr@surgery.example"}],"address":"2 Example Street"}""")
        .andExpect(status().isCreated());

    final List<Document> audits = mongoTemplate.getCollection(
            V043CreateCoparentCollections.AUDITS)
        .find(new Document("entityType", "contact")).into(new java.util.ArrayList<>());
    assertThat(audits).singleElement().satisfies(audit -> {
      final String json = audit.toJson();
      assertThat(json).contains("HEALTH").doesNotContain("Dr Example")
          .doesNotContain("07700").doesNotContain("surgery.example")
          .doesNotContain("Example Street");
      assertThat(audit.get("changes", Document.class)).containsKey("parentId");
    });
  }

  @Test
  void someoneOutsideTheFamilySeesNothing() throws Exception {
    final Fixture f = family(true);
    final String id = id(create(f, "alice", contact("SCHOOL", "Office"))
        .andExpect(status().isCreated()).andReturn());

    mockMvc.perform(get(CONTACTS, f.familyId()).with(user("mallory")))
        .andExpect(status().isNotFound());
    mockMvc.perform(get(CONTACTS + "/{id}", f.familyId(), id).with(user("mallory")))
        .andExpect(status().isNotFound());
    create(f, "mallory", contact("SCHOOL", "x")).andExpect(status().isNotFound());

    mockMvc.perform(get("/api/coparent/me").with(user("mallory"))).andExpect(status().isOk());
    final String other = createFamily("mallory");
    mockMvc.perform(get(CONTACTS + "/{id}", other, id).with(user("mallory")))
        .andExpect(status().isNotFound());
    mockMvc.perform(put(CONTACTS + "/{id}", other, id).with(user("mallory"))
            .contentType(MediaType.APPLICATION_JSON)
            .content(withVersion(contact("SCHOOL", "Hijacked"), 1)))
        .andExpect(status().isNotFound());
  }

  // ---- helpers -----------------------------------------------------------------------------

  private static String contact(final String kind, final String name) {
    return """
        {"kind":"%s","name":"%s","phones":[{"label":null,"value":"0123 456"}]}"""
        .formatted(kind, name);
  }

  private static String withVersion(final String json, final int version) {
    return json.substring(0, json.lastIndexOf('}')) + ",\"version\":" + version + "}";
  }

  private ResultActions create(final Fixture f, final String who, final String json)
      throws Exception {
    return mockMvc.perform(post(CONTACTS, f.familyId()).with(user(who))
        .contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private ResultActions edit(final Fixture f, final String who, final String id,
      final String json) throws Exception {
    return mockMvc.perform(put(CONTACTS + "/{id}", f.familyId(), id).with(user(who))
        .contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private static String id(final MvcResult result) throws Exception {
    return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
  }

  private String createFamily(final String who) throws Exception {
    final MvcResult family = mockMvc.perform(post("/api/coparent/families").with(user(who))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"name":"Example Family","timeZone":"Europe/London","fullName":"%s Example"}
                """.formatted(who)))
        .andExpect(status().isCreated()).andReturn();
    return JsonPath.read(family.getResponse().getContentAsString(), "$.id");
  }

  private Fixture family(final boolean bobJoins) throws Exception {
    mockMvc.perform(get("/api/coparent/me").with(user("alice"))).andExpect(status().isOk());
    final String familyId = createFamily("alice");
    mockMvc.perform(post("/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"bob@example.com\",\"role\":\"co-parent\"}"))
        .andExpect(status().isCreated());
    String bobId = null;
    if (bobJoins) {
      final Invitation invitation = invitations.findAll().getFirst();
      mockMvc.perform(post("/api/coparent/invitations/accept").with(user("bob"))
              .contentType(MediaType.APPLICATION_JSON)
              .content("{\"token\":\"" + invitation.token() + "\"}"))
          .andExpect(status().isOk());
      bobId = parentId(familyId, "bob");
    }
    final MvcResult child = mockMvc.perform(post("/api/coparent/families/{familyId}/children",
            familyId).with(user("alice")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"fullName\":\"Robin\",\"dateOfBirth\":\"2018-04-03\"}"))
        .andExpect(status().isCreated()).andReturn();
    return new Fixture(familyId, JsonPath.read(child.getResponse().getContentAsString(), "$.id"),
        parentId(familyId, "alice"), bobId);
  }

  private String parentId(final String familyId, final String who) throws Exception {
    final MvcResult profile = mockMvc.perform(get("/api/coparent/me").with(user(who)))
        .andExpect(status().isOk()).andReturn();
    final List<String> ids = JsonPath.read(profile.getResponse().getContentAsString(),
        "$.profiles[?(@.familyId=='" + familyId + "')].id");
    return ids.getFirst();
  }

  private JwtRequestPostProcessor user(final String subject) {
    return jwt().jwt(token -> token.subject("auth0|" + subject)
        .claim("https://coparents.simonrowe.dev/email", subject + "@example.com"));
  }

  private record Fixture(String familyId, String childId, String aliceId, String bobId) {
  }
}
