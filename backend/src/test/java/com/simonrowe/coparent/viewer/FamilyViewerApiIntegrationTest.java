package com.simonrowe.coparent.viewer;

import static com.simonrowe.coparent.ViewerTestFamily.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.coparent.ViewerTestFamily;
import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.FamilyViewerRepository;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Family viewers end to end (spec 059): what a viewer sees, what each grant adds, how a parent
 * hides an event or shares a document, and the invitation rules. What a viewer may call at all
 * is pinned for every endpoint by {@code CoparentViewerEndpointSweepTest}.
 */
@TestPropertySource(properties = "coparent.enabled=true")
class FamilyViewerApiIntegrationTest extends AbstractIntegrationTest {

  private static final String FAMILY = "/api/coparent/families/{familyId}";

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongoTemplate;

  @Autowired
  private InvitationRepository invitations;

  @Autowired
  private FamilyViewerRepository viewers;

  @Autowired
  private ParentRepository parents;

  @MockitoBean
  private ViewerMailer viewerMailer;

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
  void viewerSeesTheFamilyButNoEmailsMedicalNotesHistoryOrArchive() throws Exception {
    final String contactId = family.contact("School office");
    family.archive("contacts", family.contact("Old tutor"));
    family.addViewer("grandma", false, false);

    mockMvc.perform(get("/api/coparent/families").with(user("grandma")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id", is(family.familyId)))
        .andExpect(jsonPath("$[0].membership.kind", is("viewer")))
        .andExpect(jsonPath("$[0].membership.role", is("viewer")))
        .andExpect(jsonPath("$[0].membership.permissions", containsInAnyOrder("FAMILY_READ",
            "MEMBERS_READ", "CHILDREN_READ", "CALENDAR_READ", "CONTACTS_READ",
            "FAMILY_LEAVE", "LEARNING")));
    mockMvc.perform(get("/api/coparent/me").with(user("grandma")))
        .andExpect(jsonPath("$.isNewUser", is(false)));
    mockMvc.perform(get(FAMILY + "/parents", family.familyId).with(user("grandma")))
        .andExpect(jsonPath("$[*].fullName", hasSize(2)))
        .andExpect(jsonPath("$[0].email", nullValue()))
        .andExpect(jsonPath("$[1].email", nullValue()));
    mockMvc.perform(get(FAMILY + "/children", family.familyId).with(user("grandma")))
        .andExpect(jsonPath("$[0].fullName", is("Robin")))
        .andExpect(jsonPath("$[0].medicalNotes", nullValue()));
    mockMvc.perform(get("/api/coparent/children/{id}", family.childId).with(user("grandma")))
        .andExpect(jsonPath("$.medicalNotes", nullValue()));
    mockMvc.perform(get(FAMILY + "/contacts", family.familyId).with(user("grandma")))
        .andExpect(jsonPath("$[*].name", contains("School office")));
    mockMvc.perform(get(FAMILY + "/contacts/{id}", family.familyId, contactId)
            .with(user("grandma")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.history", empty()));
    mockMvc.perform(get(FAMILY + "/contacts?archived=true", family.familyId).with(user("grandma")))
        .andExpect(status().isForbidden());
    mockMvc.perform(get(FAMILY + "/documents", family.familyId).with(user("grandma")))
        .andExpect(status().isForbidden());

    // The parents see exactly what they did before.
    mockMvc.perform(get(FAMILY + "/parents", family.familyId).with(user("bob")))
        .andExpect(jsonPath("$[*].email", hasItem("alice@example.com")));
    mockMvc.perform(get("/api/coparent/children/{id}", family.childId).with(user("bob")))
        .andExpect(jsonPath("$.medicalNotes", is("Peanut allergy")));
    mockMvc.perform(get(FAMILY + "/contacts/{id}", family.familyId, contactId).with(user("bob")))
        .andExpect(jsonPath("$.history", hasSize(1)));
  }

  @Test
  void medicalNotesGrantShowsThemAndNothingElse() throws Exception {
    family.addViewer("grandma", true, false);

    mockMvc.perform(get(FAMILY + "/children", family.familyId).with(user("grandma")))
        .andExpect(jsonPath("$[0].medicalNotes", is("Peanut allergy")));
    mockMvc.perform(get(FAMILY + "/documents", family.familyId).with(user("grandma")))
        .andExpect(status().isForbidden());
  }

  @Test
  void sharedDocumentsGrantShowsOnlySharedUnarchivedDocumentsAndTheirFiles()
      throws Exception {
    final String[] passport = family.document("Passport", true);
    final String[] report = family.document("School report", false);
    final String[] oldLetter = family.document("Old consent letter", true);
    family.archive("documents", oldLetter[0]);
    family.addViewer("grandma", false, true);

    mockMvc.perform(get(FAMILY + "/documents", family.familyId).with(user("grandma")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].title", contains("Passport")))
        .andExpect(jsonPath("$[0].sharedWithViewers", is(true)));
    mockMvc.perform(get(FAMILY + "/documents/{id}", family.familyId, passport[0])
            .with(user("grandma")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.history", empty()));
    mockMvc.perform(get(FAMILY + "/documents/{id}/files/{file}", family.familyId, passport[0],
            passport[1]).with(user("grandma")))
        .andExpect(status().isOk());
    // An unshared or archived document, and its file, answer as if they did not exist.
    for (final String[] hidden : List.of(report, oldLetter)) {
      mockMvc.perform(get(FAMILY + "/documents/{id}", family.familyId, hidden[0])
              .with(user("grandma")))
          .andExpect(status().isNotFound());
      mockMvc.perform(get(FAMILY + "/documents/{id}/files/{file}", family.familyId, hidden[0],
              hidden[1]).with(user("grandma")))
          .andExpect(status().isNotFound());
    }
    mockMvc.perform(get(FAMILY + "/children", family.familyId).with(user("grandma")))
        .andExpect(jsonPath("$[0].medicalNotes", nullValue()));
    // Parents still see every document, shared or not.
    mockMvc.perform(get(FAMILY + "/documents", family.familyId).with(user("bob")))
        .andExpect(jsonPath("$[*].title", containsInAnyOrder("Passport", "School report")));
  }

  @Test
  void documentEditThatSaysNothingAboutSharingKeepsIt() throws Exception {
    final String[] passport = family.document("Passport", true);
    family.put("alice", FAMILY + "/documents/{id}", """
        {"childIds":[],"section":"IDENTITY","title":"Robin's passport","datedOn":"2025-08-02",
         "version":1}""", family.familyId, passport[0])
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sharedWithViewers", is(true)));
    family.put("alice", FAMILY + "/documents/{id}", """
        {"childIds":[],"section":"IDENTITY","title":"Robin's passport","datedOn":"2025-08-02",
         "version":2,"sharedWithViewers":false}""", family.familyId, passport[0])
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sharedWithViewers", is(false)));
  }

  @Test
  void parentsOnlyEventsAreNeverShownToViewers() throws Exception {
    final String school = family.event("alice", "school", "Sports day", "");
    final String mediation = family.event("alice", "appointment", "Mediation",
        "\"parentsOnly\":true");
    family.addViewer("grandma", true, true);

    mockMvc.perform(get(FAMILY + "/events", family.familyId).with(user("grandma")))
        .andExpect(jsonPath("$[*].title", contains("Sports day")));
    mockMvc.perform(get(FAMILY + "/events/{id}", family.familyId, school).with(user("grandma")))
        .andExpect(status().isOk());
    mockMvc.perform(get(FAMILY + "/events/{id}", family.familyId, mediation).with(user("grandma")))
        .andExpect(status().isNotFound());

    mockMvc.perform(get(FAMILY + "/events", family.familyId).with(user("bob")))
        .andExpect(jsonPath("$[*].title", containsInAnyOrder("Sports day", "Mediation")));
    mockMvc.perform(get(FAMILY + "/events/{id}", family.familyId, mediation).with(user("bob")))
        .andExpect(jsonPath("$.parentsOnly", is(true)));
  }

  @Test
  void eventEditWithoutTheFlagKeepsItAndCustodyCannotBeHidden() throws Exception {
    final String mediation = family.event("alice", "appointment", "Mediation",
        "\"parentsOnly\":true");
    family.put("bob", FAMILY + "/events/{id}", """
        {"type":"appointment","title":"Mediation (moved)","startDate":"2026-12-11T00:00:00Z",
         "allDay":true,"childIds":["%s"]}""".formatted(family.childId), family.familyId,
        mediation)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.parentsOnly", is(true)));

    mockMvc.perform(post(FAMILY + "/events", family.familyId).with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"type":"custody","title":"Alice's week","startDate":"2026-12-10T00:00:00Z",
                 "allDay":true,"parentId":"%s","childIds":["%s"],"parentsOnly":true}"""
                .formatted(family.aliceId, family.childId)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", containsString("Custody is always shown")));
  }

  @Test
  void eitherParentInvitesViewersAndTheOtherParentIsTold() throws Exception {
    family.inviteViewer("bob", "grandma", true, false)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.role", is("viewer")));

    verify(viewerMailer).invited(argThat(to -> to.id().toHexString().equals(family.aliceId)),
        argThat(from -> from.id().toHexString().equals(family.bobId)),
        argThat(viewer -> viewer.grants().medicalNotes() && !viewer.grants().sharedDocuments()
            && "Grandma".equals(viewer.relationship())));
    verify(viewerMailer, never()).invited(
        argThat(to -> to.id().toHexString().equals(family.bobId)), any(), any());
    mockMvc.perform(get(FAMILY + "/viewers", family.familyId).with(user("alice")))
        .andExpect(jsonPath("$[0].status", is("invited")))
        .andExpect(jsonPath("$[0].fullName", is("Pat")))
        .andExpect(jsonPath("$[0].relationship", is("Grandma")))
        .andExpect(jsonPath("$[0].grants.medicalNotes", is(true)));

    // A co-parent may invite a viewer, but still not a parent.
    mockMvc.perform(post(FAMILY + "/invitations", family.familyId).with(user("bob"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"carol@example.com\",\"role\":\"co-parent\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void viewerIsNeverStoredAsParent() throws Exception {
    family.addViewer("grandma", true, true);

    final List<Parent> rows = parents.findAll().stream()
        .filter(parent -> family.familyId.equals(
            parent.familyId() == null ? null : parent.familyId().toHexString()))
        .toList();
    assertThat(rows).extracting(Parent::email)
        .containsExactlyInAnyOrder("alice@example.com", "bob@example.com");
    mockMvc.perform(get(FAMILY + "/parents?includeInvited=true", family.familyId)
            .with(user("alice")))
        .andExpect(jsonPath("$[*].email", not(hasItem("grandma@example.com"))));
    mockMvc.perform(get("/api/coparent/families/{id}", family.familyId).with(user("alice")))
        .andExpect(jsonPath("$.parentIds", hasSize(2)));
  }

  @Test
  void parentChangesGrantsAndTheViewerSeesTheChangeOnTheirNextRequest() throws Exception {
    family.addViewer("grandma", false, false);
    final String viewerId = viewers.findAll().getFirst().id().toHexString();

    mockMvc.perform(patch(FAMILY + "/viewers/{id}", family.familyId, viewerId).with(user("bob"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"grants\":{\"medicalNotes\":true,\"sharedDocuments\":false}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.grants.medicalNotes", is(true)))
        .andExpect(jsonPath("$.relationship", is("Grandma")));
    mockMvc.perform(get(FAMILY + "/children", family.familyId).with(user("grandma")))
        .andExpect(jsonPath("$[0].medicalNotes", is("Peanut allergy")));

    mockMvc.perform(patch(FAMILY + "/viewers/{id}", family.familyId, viewerId).with(user("bob"))
            .contentType(MediaType.APPLICATION_JSON).content("{\"relationship\":null}"))
        .andExpect(jsonPath("$.relationship", nullValue()))
        .andExpect(jsonPath("$.grants.medicalNotes", is(true)));
  }

  @Test
  void removingViewerTakesEffectAtOnceAndReinvitingStartsAfresh() throws Exception {
    family.addViewer("grandma", true, true);
    final String viewerId = viewers.findAll().getFirst().id().toHexString();

    mockMvc.perform(post(FAMILY + "/viewers/{id}/remove", family.familyId, viewerId)
            .with(user("bob")))
        .andExpect(status().isNoContent());
    mockMvc.perform(get(FAMILY + "/events", family.familyId).with(user("grandma")))
        .andExpect(status().isNotFound());
    mockMvc.perform(get("/api/coparent/families").with(user("grandma")))
        .andExpect(jsonPath("$", empty()));
    mockMvc.perform(get(FAMILY + "/viewers", family.familyId).with(user("alice")))
        .andExpect(jsonPath("$", empty()));

    family.inviteViewer("alice", "grandma", false, false).andExpect(status().isCreated());
    family.acceptAs("grandma").andExpect(status().isOk());
    final List<FamilyViewer> rows = viewers.findAll();
    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst().id().toHexString()).isEqualTo(viewerId);
    assertThat(rows.getFirst().grants()).isEqualTo(FamilyViewer.Grants.NONE);
    mockMvc.perform(get(FAMILY + "/children", family.familyId).with(user("grandma")))
        .andExpect(jsonPath("$[0].medicalNotes", nullValue()));
  }

  @Test
  void removingInvitedViewerCancelsTheirInvitation() throws Exception {
    family.inviteViewer("alice", "grandma", false, false).andExpect(status().isCreated());
    final String viewerId = viewers.findAll().getFirst().id().toHexString();

    mockMvc.perform(post(FAMILY + "/viewers/{id}/remove", family.familyId, viewerId)
            .with(user("alice")))
        .andExpect(status().isNoContent());
    assertThat(invitations.findAll()).filteredOn(i -> "grandma@example.com".equals(i.email()))
        .extracting(i -> i.status()).containsExactly("canceled");
  }

  @Test
  void viewerCanLeave() throws Exception {
    family.addViewer("grandma", false, false);

    mockMvc.perform(post(FAMILY + "/viewers/leave", family.familyId).with(user("grandma")))
        .andExpect(status().isNoContent());
    mockMvc.perform(get(FAMILY, family.familyId).with(user("grandma")))
        .andExpect(status().isNotFound());
    // A parent cannot "leave" through the viewer route.
    mockMvc.perform(post(FAMILY + "/viewers/leave", family.familyId).with(user("bob")))
        .andExpect(status().isForbidden());
  }

  @Test
  void onePersonHoldsOneMembership() throws Exception {
    // A parent's address cannot be invited to view.
    mockMvc.perform(post(FAMILY + "/invitations", family.familyId).with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"bob@example.com\",\"role\":\"viewer\"}"))
        .andExpect(status().isBadRequest());
    // A viewer cannot be invited as a parent until they are removed.
    family.addViewer("grandma", false, false);
    mockMvc.perform(post(FAMILY + "/invitations", family.familyId).with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"grandma@example.com\",\"role\":\"co-parent\"}"))
        .andExpect(status().isBadRequest());
    // Nor invited to view twice.
    family.inviteViewer("alice", "grandma", false, false).andExpect(status().isBadRequest());
  }

  @Test
  void parentOfTheFamilyCannotAcceptViewerInvitationToIt() throws Exception {
    // Invite an address bob will sign in with: bob's token says bob@example.com, so the
    // invitation must be to that address. It cannot be created (bob is a parent), so plant one.
    family.inviteViewer("alice", "grandma", false, false).andExpect(status().isCreated());
    final var invitation = invitations.findAll().stream()
        .filter(i -> "grandma@example.com".equals(i.email())).findFirst().orElseThrow();
    invitations.save(new com.simonrowe.coparent.model.Invitation(invitation.id(),
        invitation.familyId(), "bob@example.com", "viewer", "pending", invitation.token(),
        invitation.sentAt(), invitation.expiresAt(), null, null, null, null,
        invitation.createdAt(), invitation.updatedAt(), invitation.invitedBy()));

    final MvcResult refused = mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("bob")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + invitation.token() + "\"}"))
        .andExpect(status().isBadRequest()).andReturn();
    assertThat((String) JsonPath.read(refused.getResponse().getContentAsString(), "$.message"))
        .contains("already a parent");
    // The token was not consumed.
    assertThat(invitations.findById(invitation.id()).orElseThrow().status())
        .isEqualTo("pending");
  }
}
