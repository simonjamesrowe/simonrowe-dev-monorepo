package com.simonrowe.coparent.calendar;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.coparent.model.Invitation;
import com.simonrowe.coparent.model.Parent;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.migration.changeunits.V043CreateCoparentCollections;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Activities are marked with whoever has the children that day, against real MongoDB, using
 * the arrangement CoParent was asked to hold for December 2026: from Monday 30 November, Alice
 * 2 days, Bob 2, Alice 5, Bob 5; Bob from Friday 18 December to Christmas Day; Alice from
 * Christmas Day to Tuesday 5 January; then the rota again, in step.
 */
@TestPropertySource(properties = "coparent.enabled=true")
class CustodyMarkingIntegrationTest extends AbstractIntegrationTest {

  private static final String EVENTS = "/api/coparent/families/{familyId}/events";
  private static final String EVENT = "/api/coparent/families/{familyId}/events/{eventId}";

  private static final List<String> COLLECTIONS = List.of(
      V043CreateCoparentCollections.FAMILIES,
      V043CreateCoparentCollections.PARENTS,
      V043CreateCoparentCollections.CHILDREN,
      V043CreateCoparentCollections.INVITATIONS,
      V043CreateCoparentCollections.ONBOARDING,
      V043CreateCoparentCollections.EVENTS,
      V043CreateCoparentCollections.CATEGORIES,
      V043CreateCoparentCollections.SCHEDULE_CHANGES,
      V043CreateCoparentCollections.AUDITS);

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

  @Test
  void marksActivitiesWithTheRotaParentAndTheHolidayOverIt() throws Exception {
    final Fixture fixture = family();
    create(fixture, rota(fixture)).andExpect(status().isCreated())
        .andExpect(jsonPath("$.recurring.frequency", is("rota")))
        .andExpect(jsonPath("$.recurring.rota[2].days", is(5)))
        .andExpect(jsonPath("$.parentsFromCustody", is(false)));

    // Created before the holiday, so it is re-marked when the holiday arrives.
    final String inTheHoliday = activity(fixture, "2026-12-20");
    expectMarked(fixture, inTheHoliday, fixture.alice());

    final String holiday = id(create(fixture, custody(fixture, fixture.bob(), "2026-12-18",
        "2026-12-25")));
    create(fixture, custody(fixture, fixture.alice(), "2026-12-25", "2027-01-05"))
        .andExpect(status().isCreated());

    expectMarked(fixture, activity(fixture, "2026-12-02"), fixture.bob());
    expectMarked(fixture, activity(fixture, "2026-12-04"), fixture.alice());
    expectMarked(fixture, inTheHoliday, fixture.bob());
    // Christmas Day is in both stretches; the incoming parent has it.
    expectMarked(fixture, activity(fixture, "2026-12-25"), fixture.alice());
    expectMarked(fixture, activity(fixture, "2027-01-05"), fixture.alice());
    // The rota picks up in step: 6 January is the first of Bob's five days.
    expectMarked(fixture, activity(fixture, "2027-01-06"), fixture.bob());
    expectMarked(fixture, activity(fixture, "2027-01-11"), fixture.alice());

    mockMvc.perform(delete(EVENT, fixture.familyId(), holiday).with(user("alice")))
        .andExpect(status().isNoContent());
    expectMarked(fixture, inTheHoliday, fixture.alice());
  }

  @Test
  void namesCoParentWhoHasNotJoinedAndKeepsThemWhenTheyDo() throws Exception {
    final Fixture fixture = invitedFamily();
    create(fixture, rota(fixture)).andExpect(status().isCreated());
    create(fixture, custody(fixture, fixture.bob(), "2026-12-18", "2026-12-25"))
        .andExpect(status().isCreated());
    final String inTheRota = activity(fixture, "2026-12-02");
    final String inTheHoliday = activity(fixture, "2026-12-20");
    expectMarked(fixture, inTheRota, fixture.bob());
    expectMarked(fixture, inTheHoliday, fixture.bob());

    accept();
    org.assertj.core.api.Assertions.assertThat(parentId("bob")).isEqualTo(fixture.bob());
    mockMvc.perform(get(EVENT, fixture.familyId(), inTheHoliday).with(user("bob")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.parentIds", contains(fixture.bob())));
  }

  @Test
  void refusesCoParentWhoseInvitationWasCancelled() throws Exception {
    final Fixture fixture = invitedFamily();
    final Invitation invitation = invitations.findAll().getFirst();
    mockMvc.perform(post("/api/coparent/invitations/{id}/cancel", invitation.id())
            .with(user("alice")))
        .andExpect(status().is2xxSuccessful());
    create(fixture, custody(fixture, fixture.bob(), "2026-12-18", "2026-12-25"))
        .andExpect(status().isBadRequest());
    create(fixture, rota(fixture)).andExpect(status().isBadRequest());
  }

  @Test
  void neverRemarksParentSomebodyChose() throws Exception {
    final Fixture fixture = family();
    create(fixture, rota(fixture)).andExpect(status().isCreated());
    final String chosen = id(create(fixture, """
        {"type":"activity","title":"Dentist","startDate":"2026-12-02T00:00:00Z",
         "startTime":"09:00","endTime":"09:30","allDay":false,"childIds":["%s"],
         "parentIds":["%s"],"parentsFromCustody":false}
        """.formatted(fixture.childId(), fixture.alice())));
    create(fixture, custody(fixture, fixture.bob(), "2026-12-01", "2026-12-03"))
        .andExpect(status().isCreated());

    mockMvc.perform(get(EVENT, fixture.familyId(), chosen).with(user("bob")))
        .andExpect(jsonPath("$.parentIds", contains(fixture.alice())))
        .andExpect(jsonPath("$.parentsFromCustody", is(false)));

    // An edit that keeps the marked parent, without saying how it was chosen, keeps it marked.
    final String marked = activity(fixture, "2026-12-08");
    mockMvc.perform(put(EVENT, fixture.familyId(), marked).with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"type":"activity","title":"Football, renamed",
                 "startDate":"2026-12-08T00:00:00Z","startTime":"17:00","endTime":"18:00",
                 "allDay":false,"childIds":["%s"],"parentIds":["%s"]}
                """.formatted(fixture.childId(), fixture.alice())))
        .andExpect(jsonPath("$.parentsFromCustody", is(true)));
  }

  @Test
  void repeatingActivityIsMarkedPerOccurrenceByTheCalendar() throws Exception {
    final Fixture fixture = family();
    create(fixture, rota(fixture)).andExpect(status().isCreated());
    create(fixture, """
        {"type":"activity","title":"Football","startDate":"2026-12-01T00:00:00Z",
         "startTime":"17:00","endTime":"18:00","allDay":false,"childIds":["%s"],
         "recurring":{"frequency":"weekly","days":["tuesday"]}}
        """.formatted(fixture.childId()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.parentIds", empty()))
        .andExpect(jsonPath("$.parentsFromCustody", is(true)));
  }

  @Test
  void refusesRotaThatIsNotCustodyOrNamesStranger() throws Exception {
    final Fixture fixture = family();
    create(fixture, rota(fixture).replace("\"custody\"", "\"activity\""))
        .andExpect(status().isBadRequest());
    create(fixture, rota(fixture).replace(fixture.bob(), "0123456789abcdef01234567"))
        .andExpect(status().isBadRequest());
    create(fixture, rota(fixture).replace("\"days\":5", "\"days\":0"))
        .andExpect(status().isBadRequest());
  }

  private String rota(final Fixture fixture) {
    return """
        {"type":"custody","title":"Custody rota","startDate":"2026-11-30T00:00:00Z",
         "allDay":true,"childIds":["%s"],"recurring":{"frequency":"rota","rota":[
         {"parentId":"%s","days":2},{"parentId":"%s","days":2},
         {"parentId":"%s","days":5},{"parentId":"%s","days":5}]}}
        """.formatted(fixture.childId(), fixture.alice(), fixture.bob(), fixture.alice(),
        fixture.bob());
  }

  private String custody(final Fixture fixture, final String parentId, final String start,
      final String end) {
    return """
        {"type":"custody","title":"Holiday","startDate":"%sT00:00:00Z",
         "endDate":"%sT00:00:00Z","allDay":true,"parentId":"%s","childIds":["%s"]}
        """.formatted(start, end, parentId, fixture.childId());
  }

  private String activity(final Fixture fixture, final String date) throws Exception {
    return id(create(fixture, """
        {"type":"activity","title":"Football","startDate":"%sT00:00:00Z",
         "startTime":"17:00","endTime":"18:00","allDay":false,"childIds":["%s"],
         "parentIds":[]}
        """.formatted(date, fixture.childId())));
  }

  private void expectMarked(final Fixture fixture, final String eventId, final String parentId)
      throws Exception {
    mockMvc.perform(get(EVENT, fixture.familyId(), eventId).with(user("alice")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.parentIds", contains(parentId)))
        .andExpect(jsonPath("$.parentsFromCustody", is(true)));
  }

  private ResultActions create(final Fixture fixture, final String json) throws Exception {
    return mockMvc.perform(post(EVENTS, fixture.familyId()).with(user("alice"))
        .contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private static String id(final ResultActions result) throws Exception {
    final MvcResult created = result.andExpect(status().isCreated()).andReturn();
    return JsonPath.read(created.getResponse().getContentAsString(), "$.id");
  }

  private Fixture family() throws Exception {
    final Fixture fixture = invitedFamily();
    accept();
    return fixture;
  }

  // Bob's row is reserved at invitation and adopted, same id, when he accepts.
  private Fixture invitedFamily() throws Exception {
    mockMvc.perform(get("/api/coparent/me").with(user("alice"))).andExpect(status().isOk());
    final MvcResult familyResult = mockMvc.perform(post("/api/coparent/families")
            .with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"name":"Example Family","timeZone":"Europe/London","fullName":"Alice"}
                """))
        .andExpect(status().isCreated()).andReturn();
    final String familyId = JsonPath.read(familyResult.getResponse().getContentAsString(), "$.id");
    mockMvc.perform(post("/api/coparent/families/{familyId}/invitations", familyId)
            .with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"bob@example.com\",\"role\":\"co-parent\"}"))
        .andExpect(status().isCreated());
    final MvcResult childResult = mockMvc.perform(post(
            "/api/coparent/families/{familyId}/children", familyId)
            .with(user("alice"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"fullName\":\"Robin\",\"dateOfBirth\":\"2018-04-03\"}"))
        .andExpect(status().isCreated()).andReturn();
    return new Fixture(familyId,
        JsonPath.read(childResult.getResponse().getContentAsString(), "$.id"),
        parentId("alice"), invitedParentId("bob@example.com"));
  }

  private void accept() throws Exception {
    final Invitation invitation = invitations.findAll().getFirst();
    mockMvc.perform(post("/api/coparent/invitations/accept")
            .with(user("bob"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + invitation.token() + "\"}"))
        .andExpect(status().isOk());
  }

  private String invitedParentId(final String email) {
    return mongoTemplate.findOne(Query.query(Criteria.where("email").is(email)
        .and("status").is("invited")), Parent.class).id().toHexString();
  }

  private String parentId(final String subject) {
    return mongoTemplate.findOne(Query.query(Criteria.where("auth0Id").is("auth0|" + subject)),
        Parent.class).id().toHexString();
  }

  private JwtRequestPostProcessor user(final String subject) {
    return jwt().jwt(token -> token.subject("auth0|" + subject)
        .claim("https://coparents.simonrowe.dev/email", subject + "@example.com"));
  }

  private record Fixture(String familyId, String childId, String alice, String bob) {
  }
}
