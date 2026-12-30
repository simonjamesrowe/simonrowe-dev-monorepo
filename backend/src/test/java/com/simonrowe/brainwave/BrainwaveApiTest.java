package com.simonrowe.brainwave;

import static com.simonrowe.AdminTestAuth.ADMIN_AUTHORITY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.simonrowe.AbstractIntegrationTest;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class BrainwaveApiTest extends AbstractIntegrationTest {

  private static final String API = "/api/brainwave";
  private static final String PIP = """
      {"nickname":"Pip","mascot":"fox","year":3}""";
  private static final String PICTURES = "[\"bike\",\"moon\",\"socks\"]";

  @Autowired
  private BrainwaveMongo mongo;

  @Autowired
  private WordBook book;

  @Autowired
  private Trials trials;

  @BeforeEach
  void startEmpty() {
    BrainwaveTestData.empty(mongo.template());
    WordLibrary.seed(mongo.template(), book, Instant.now());
  }

  static JwtRequestPostProcessor grownUp(final String subject) {
    return jwt().jwt(token -> token.subject(subject)).authorities(ADMIN_AUTHORITY);
  }

  private ResultActions send(final MockHttpServletRequestBuilder request, final String body)
      throws Exception {
    return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private static <T> T read(final ResultActions result, final String path) throws Exception {
    return JsonPath.read(result.andExpect(status().isOk()).andReturn().getResponse()
        .getContentAsString(), path);
  }

  private String addPip(final String subject) throws Exception {
    return read(send(post(API + "/family/children").with(grownUp(subject)), PIP),
        "$.children[0].id");
  }

  private String setUpLaptop(final String subject) throws Exception {
    return read(send(post(API + "/family/devices").with(grownUp(subject)),
        "{\"label\":\"Kitchen laptop\"}"), "$.token");
  }

  private ResultActions signIn(final String laptop, final String child, final String pictures)
      throws Exception {
    return send(post(API + "/play/sign-in").header(PlaySessionFilter.HEADER, laptop), """
        {"childId":"%s","pictures":%s}""".formatted(child, pictures));
  }

  private ResultActions choose(final String laptop, final String child, final String pictures)
      throws Exception {
    return send(post(API + "/play/pictures").header(PlaySessionFilter.HEADER, laptop), """
        {"childId":"%s","pictures":%s}""".formatted(child, pictures));
  }

  /** Pip's first time playing: choosing the pictures signs them in. */
  private String signInPip(final String laptop, final String child) throws Exception {
    return read(choose(laptop, child, PICTURES), "$.token");
  }

  private ResultActions asChild(final MockHttpServletRequestBuilder request) throws Exception {
    return mockMvc.perform(request);
  }

  @Test
  void eachSessionOpensOnlyItsOwnPages() throws Exception {
    mockMvc.perform(get(API + "/family")).andExpect(status().isUnauthorized());
    mockMvc.perform(get(API + "/family").with(jwt())).andExpect(status().isForbidden());
    mockMvc.perform(get(API + "/play/home")).andExpect(status().isUnauthorized());
    mockMvc.perform(get(API + "/play/home").with(grownUp("a"))).andExpect(status().isForbidden());

    final String child = addPip("a");
    final String laptop = setUpLaptop("a");
    mockMvc.perform(get(API + "/play/who").header(PlaySessionFilter.HEADER, laptop))
        .andExpect(status().isOk()).andExpect(jsonPath("$[*].nickname", contains("Pip")))
        .andExpect(content().string(not(containsString("ictureHash"))));
    mockMvc.perform(get(API + "/play/home").header(PlaySessionFilter.HEADER, laptop))
        .andExpect(status().isForbidden());

    final String pip = signInPip(laptop, child);
    mockMvc.perform(get(API + "/play/home").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isOk()).andExpect(jsonPath("$.nickname").value("Pip"));
    mockMvc.perform(get(API + "/play/who").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isForbidden());
    mockMvc.perform(get(API + "/family").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/admin/blogs").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void removingLaptopSignsEveryoneOnItOut() throws Exception {
    final String child = addPip("a");
    final String laptop = setUpLaptop("a");
    final String pip = signInPip(laptop, child);
    final String device =
        read(mockMvc.perform(get(API + "/family").with(grownUp("a"))), "$.devices[0].id");

    mockMvc.perform(delete(API + "/family/devices/" + device).with(grownUp("b")))
        .andExpect(status().isOk());
    mockMvc.perform(get(API + "/play/home").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isOk());
    mockMvc.perform(delete(API + "/family/devices/" + device).with(grownUp("a")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.devices", hasSize(0)));

    for (final String token : List.of(laptop, pip)) {
      mockMvc.perform(get(API + "/play/home").header(PlaySessionFilter.HEADER, token))
          .andExpect(status().isUnauthorized());
    }
  }

  @Test
  void wrongPicturesAreLockedOutAfterFiveTriesEvenIfTheSixthIsRight() throws Exception {
    final String child = addPip("a");
    final String laptop = setUpLaptop("a");
    signInPip(laptop, child);
    for (int attempt = 0; attempt < SecretPictures.TRIES; attempt++) {
      signIn(laptop, child, "[\"moon\",\"bike\",\"socks\"]").andExpect(status().isForbidden());
    }
    signIn(laptop, child, PICTURES).andExpect(status().isTooManyRequests());

    // A grown-up letting them choose again ends the wait on that laptop.
    mockMvc.perform(delete(API + "/family/children/" + child + "/pictures").with(grownUp("a")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.children[0].choosing").value(true));
    choose(laptop, child, "[\"moon\",\"moon\",\"ball\"]").andExpect(status().isOk());
    signIn(laptop, child, PICTURES).andExpect(status().isForbidden());
    signIn(laptop, child, "[\"moon\",\"moon\",\"ball\"]").andExpect(status().isOk());
  }

  @Test
  void childChoosesTheirOwnPicturesOnceAndKeepsThemWhenTheirDetailsChange() throws Exception {
    final String child = addPip("a");
    final String laptop = setUpLaptop("a");
    final MockHttpServletRequestBuilder who =
        get(API + "/play/who").header(PlaySessionFilter.HEADER, laptop);
    mockMvc.perform(who).andExpect(jsonPath("$[0].choosing").value(true));
    signIn(laptop, child, PICTURES).andExpect(status().isConflict());
    for (final String wrong : List.of("[\"bike\"]", "[\"bike\",\"moon\",\"cat\"]",
        "[\"bike\",\"moon\",null]", "null")) {
      choose(laptop, child, wrong).andExpect(status().isBadRequest());
    }

    final String pip = signInPip(laptop, child);
    asChild(get(API + "/play/home").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isOk()).andExpect(jsonPath("$.nickname").value("Pip"));
    mockMvc.perform(who).andExpect(jsonPath("$[0].choosing").value(false));
    choose(laptop, child, "[\"ball\",\"ball\",\"ball\"]").andExpect(status().isConflict());

    send(put(API + "/family/children/" + child).with(grownUp("a")), """
        {"nickname":"Pippa","mascot":"owl","year":4}""").andExpect(status().isOk())
        .andExpect(jsonPath("$.children[0].nickname").value("Pippa"))
        .andExpect(jsonPath("$.children[0].mascot").value("owl"))
        .andExpect(jsonPath("$.children[0].year").value(4))
        .andExpect(jsonPath("$.children[0].scanDay").value("FRIDAY"))
        .andExpect(jsonPath("$.children[0].choosing").value(false));
    signIn(laptop, child, PICTURES).andExpect(status().isOk());
  }

  @Test
  void onlyTheChildsOwnLaptopAndGrownUpCanSetOrForgetTheirPictures() throws Exception {
    final String child = addPip("a");
    choose(setUpLaptop("b"), child, PICTURES).andExpect(status().isNotFound());
    final String laptop = setUpLaptop("a");
    final String pip = signInPip(laptop, child);
    choose(pip, child, PICTURES).andExpect(status().isForbidden());
    send(post(API + "/play/pictures").with(grownUp("a")), "{}").andExpect(status().isForbidden());
    final String forget = API + "/family/children/" + child + "/pictures";
    mockMvc.perform(delete(forget).with(grownUp("b"))).andExpect(status().isNotFound());
    mockMvc.perform(delete(forget).header(PlaySessionFilter.HEADER, laptop))
        .andExpect(status().isUnauthorized());
    signIn(laptop, child, PICTURES).andExpect(status().isOk());
  }

  @Test
  void oneFamilyCannotReachAnother() throws Exception {
    final String child = addPip("a");
    final String laptop = setUpLaptop("b");

    signIn(laptop, child, "[\"bike\",\"moon\",\"socks\"]").andExpect(status().isNotFound());
    mockMvc.perform(get(API + "/family/children/" + child + "/progress").with(grownUp("b")))
        .andExpect(status().isNotFound());
    send(post(API + "/family/children/" + child + "/words").with(grownUp("b")),
        "{\"words\":[\"knight\"]}").andExpect(status().isNotFound());
    mockMvc.perform(delete(API + "/family/children/" + child).with(grownUp("b")))
        .andExpect(status().isNotFound());
  }

  @Test
  void playsThisWeeksWordsAndKeepsTheSpellingBackUntilItIsAnswered() throws Exception {
    final String child = addPip("a");
    send(post(API + "/family/children/" + child + "/words").with(grownUp("a")),
        "{\"words\":[\"Knight\",\"knight \",\"eight\"]}").andExpect(status().isOk())
        .andExpect(jsonPath("$.children[0].words[*].text", contains("Knight", "eight")));
    // As the worker leaves them: a sentence and a recording.
    mongo.template().updateMulti(new Query(),
        new Update()
            .set("clip", new Word.Clip("f".repeat(64) + ".mp3", 900, 3000, Instant.now())),
        Word.class);
    mongo.template().updateFirst(WordLibrary.byId("knight"),
        new Update()
            .set("sentence", "The knight rode home."), Word.class);
    final String pip = signInPip(setUpLaptop("a"), child);

    final ResultActions started = send(post(API + "/play/rounds")
        .header(PlaySessionFilter.HEADER, pip), "{}").andExpect(status().isOk())
        .andExpect(jsonPath("$.question.why").value("SCHOOL"))
        .andExpect(jsonPath("$.question.sentence").value("The _____ rode home."))
        .andExpect(jsonPath("$.question.show").doesNotExist())
        .andExpect(content().string(not(containsString("night"))));
    final String round = read(started, "$.roundId");

    send(post(API + "/play/answers").header(PlaySessionFilter.HEADER, pip),
        answer(round, 0, 1, "nite")).andExpect(status().isOk())
        .andExpect(jsonPath("$.right").value(false)).andExpect(jsonPath("$.text").value("Knight"))
        .andExpect(jsonPath("$.again").value(true)).andExpect(jsonPath("$.points").value(0))
        .andExpect(jsonPath("$.next.question.go").value(2));
    send(post(API + "/play/answers").header(PlaySessionFilter.HEADER, pip),
        answer(round, 0, 2, "KNIGHT")).andExpect(status().isOk())
        .andExpect(jsonPath("$.right").value(true)).andExpect(jsonPath("$.points").value(5))
        .andExpect(jsonPath("$.next.question.position").value(1));

    mockMvc.perform(get(API + "/family/children/" + child + "/progress").with(grownUp("a")))
        .andExpect(jsonPath("$.mistakes[0].word").value("Knight"))
        .andExpect(jsonPath("$.mistakes[0].typed").value("nite"));
    asChild(get(API + "/play/album").header(PlaySessionFilter.HEADER, pip))
        .andExpect(jsonPath("$.list", hasSize(109)))
        .andExpect(jsonPath("$.list[0].text").doesNotExist())
        .andExpect(jsonPath("$.extras[*].text", contains("Knight")));
  }

  @Test
  void playsMathsAndKeepsTheAnswerBackUntilTheQuestionIsOver() throws Exception {
    final String child = addPip("a");
    mockMvc.perform(get(API + "/play/maths")).andExpect(status().isUnauthorized());
    final String pip = signInPip(setUpLaptop("a"), child);
    asChild(get(API + "/play/maths").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isOk()).andExpect(jsonPath("$.got").value(0))
        .andExpect(jsonPath("$.strands[0].skills[0].state").value("NEED"));

    final String round = read(send(post(API + "/play/maths/rounds")
        .header(PlaySessionFilter.HEADER, pip), "{\"skill\":\"y3-add\"}")
        .andExpect(jsonPath("$.notepad").value(6))
        .andExpect(jsonPath("$.question.notepad").value(true))
        .andExpect(jsonPath("$.question.answer").doesNotExist())
        .andExpect(jsonPath("$.question.steps").doesNotExist())
        .andExpect(jsonPath("$.question.hint").isEmpty()), "$.roundId");
    send(post(API + "/play/maths/answers").header(PlaySessionFilter.HEADER, pip), """
        {"roundId":"%s","position":0,"go":1}""".formatted(round)).andExpect(status().isOk())
        .andExpect(jsonPath("$.note").isNotEmpty())
        .andExpect(jsonPath("$.next.question.position").value(0));
    send(post(API + "/play/maths/answers").header(PlaySessionFilter.HEADER, pip),
        answer(round, 0, 1, "7")).andExpect(status().isOk())
        .andExpect(jsonPath("$.right").value(false)).andExpect(jsonPath("$.method").isEmpty())
        .andExpect(jsonPath("$.next.question.hint").isNotEmpty());
    send(post(API + "/play/maths/answers").header(PlaySessionFilter.HEADER, pip), """
        {"roundId":"%s","position":0,"go":2,"showMe":true}""".formatted(round))
        .andExpect(status().isOk()).andExpect(jsonPath("$.method.layout").isNotEmpty())
        .andExpect(jsonPath("$.next.question.position").value(1));

    mockMvc.perform(get(API + "/family/children/" + child + "/progress").with(grownUp("a")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.days[0].answers").value(1))
        .andExpect(jsonPath("$.days[0].right").value(0))
        .andExpect(jsonPath("$.maths.mistakes[0].skill").value("Column adding"))
        .andExpect(jsonPath("$.maths.mistakes[0].typed").value("7"))
        .andExpect(jsonPath("$.maths.mistakes[0].rightSince").value(false));
  }

  private static String answer(final String round, final int position, final int go,
      final String typed) {
    return """
        {"roundId":"%s","position":%d,"go":%d,"typed":"%s"}"""
        .formatted(round, position, go, typed);
  }

  private void approveLion() throws Exception {
    send(put(API + "/family/stories/the-lion-and-the-mouse").with(grownUp("a")),
        "{\"status\":\"APPROVED\"}").andExpect(status().isOk());
  }

  @Test
  void storyReachesChildOnlyOnceCheckedAndWithoutItsAnswers() throws Exception {
    StoryBook.seed(mongo.template(), Instant.now());
    final String child = addPip("a");
    final String pip = signInPip(setUpLaptop("a"), child);

    mockMvc.perform(get(API + "/family/stories")).andExpect(status().isUnauthorized());
    mockMvc.perform(get(API + "/family/stories").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get(API + "/family/stories").with(jwt())).andExpect(status().isForbidden());
    asChild(get(API + "/play/reading").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isOk()).andExpect(jsonPath("$.next").isEmpty());
    asChild(get(API + "/play/reading/rounds/current").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isNoContent());
    mockMvc.perform(get(API + "/family").with(grownUp("a"))).andExpect(status().isOk())
        .andExpect(jsonPath("$.children[0].storyWeeks").value(0));

    mockMvc.perform(get(API + "/family/stories").with(grownUp("a"))).andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(40))).andExpect(jsonPath("$[0].band").value("3-4"));
    mockMvc.perform(get(API + "/family/stories/the-lion-and-the-mouse").with(grownUp("a")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.questions", hasSize(12)))
        .andExpect(jsonPath("$.questions[0].because").isNotEmpty());
    for (final String undecided : List.of("{}", "{\"status\":\"WAITING\"}")) {
      send(put(API + "/family/stories/the-lion-and-the-mouse").with(grownUp("a")), undecided)
          .andExpect(status().isBadRequest());
    }
    approveLion();
    send(put(API + "/family/stories/the-lion-and-the-mouse/questions/2").with(grownUp("a")),
        "{\"leftOut\":true}").andExpect(status().isOk())
        .andExpect(jsonPath("$.questions[1].leftOut").value(true));

    final String round = read(send(post(API + "/play/reading/rounds")
        .header(PlaySessionFilter.HEADER, pip), "{}")
        .andExpect(jsonPath("$.story.paragraphs").isNotEmpty())
        .andExpect(jsonPath("$.question.answers").doesNotExist())
        .andExpect(jsonPath("$.question.evidence").doesNotExist())
        .andExpect(jsonPath("$.question.because").doesNotExist())
        .andExpect(content().string(not(containsString("evidence")))), "$.roundId");
    send(post(API + "/play/reading/answers").header(PlaySessionFilter.HEADER, pip), """
        {"roundId":"%s","position":0,"go":1}""".formatted(round)).andExpect(status().isOk())
        .andExpect(jsonPath("$.note").isNotEmpty());
    send(post(API + "/play/reading/answers").header(PlaySessionFilter.HEADER, pip), """
        {"roundId":"%s","position":0,"go":1,"showMe":true}""".formatted(round))
        .andExpect(status().isOk()).andExpect(jsonPath("$.answer.because").isNotEmpty());

    mockMvc.perform(get(API + "/family/children/" + child + "/progress").with(grownUp("a")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.days[0].answers").value(1))
        .andExpect(jsonPath("$.reading.read").value(1))
        .andExpect(jsonPath("$.reading.mistakes[0].story").value("The Lion and the Mouse"));
  }

  @Test
  void removingChildRemovesEverythingAboutThem() throws Exception {
    final String child = addPip("a");
    final String pip = signInPip(setUpLaptop("a"), child);
    final String round = read(send(post(API + "/play/rounds")
        .header(PlaySessionFilter.HEADER, pip), "{}"), "$.roundId");
    send(post(API + "/play/answers").header(PlaySessionFilter.HEADER, pip),
        answer(round, 0, 1, "accident")).andExpect(status().isOk());
    final String sums = read(send(post(API + "/play/maths/rounds")
        .header(PlaySessionFilter.HEADER, pip), "{\"skill\":\"y3-add\"}"), "$.roundId");
    send(post(API + "/play/maths/answers").header(PlaySessionFilter.HEADER, pip),
        answer(sums, 0, 1, "7")).andExpect(status().isOk());
    StoryBook.seed(mongo.template(), Instant.now());
    approveLion();
    final String story = read(send(post(API + "/play/reading/rounds")
        .header(PlaySessionFilter.HEADER, pip), "{}"), "$.roundId");
    send(post(API + "/play/reading/answers").header(PlaySessionFilter.HEADER, pip), """
        {"roundId":"%s","position":0,"go":1,"showMe":true}""".formatted(story))
        .andExpect(status().isOk());

    mockMvc.perform(delete(API + "/family/children/" + child).with(grownUp("a")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.children", hasSize(0)));

    BrainwaveTestData.collections().filter(name -> !name.equals("removals"))
        .forEach(name -> assertThat(mongo.template().getCollection(name).find())
            .as(name).noneMatch(row -> row.toJson().contains(child)));
    assertThat(mongo.template().findById(child, Removal.class)).isNotNull();
    mockMvc.perform(get(API + "/play/home").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isUnauthorized());
  }

  private String tryAsPip(final String subject, final String child) throws Exception {
    return read(mockMvc.perform(post(API + "/family/children/" + child + "/try")
        .with(grownUp(subject))), "$.token");
  }

  @Test
  void grownUpPlaysCopyThatStartsWhereTheChildIsAndTouchesNothingOfTheirs() throws Exception {
    final String child = addPip("a");
    final String pip = signInPip(setUpLaptop("a"), child);
    final String sums = read(send(post(API + "/play/maths/rounds")
        .header(PlaySessionFilter.HEADER, pip), "{\"skill\":\"y3-count\"}"), "$.roundId");
    send(post(API + "/play/maths/answers").header(PlaySessionFilter.HEADER, pip),
        answer(sums, 0, 1, rightAnswer("maths_rounds", child))).andExpect(status().isOk());
    final List<String> before = everythingAbout(child);

    mockMvc.perform(post(API + "/family/children/" + child + "/try").with(grownUp("b")))
        .andExpect(status().isNotFound());
    final String trying = tryAsPip("a", child);

    asChild(get(API + "/play/home").header(PlaySessionFilter.HEADER, trying))
        .andExpect(status().isOk()).andExpect(jsonPath("$.nickname").value("Pip"))
        .andExpect(jsonPath("$.trying").value(true)).andExpect(jsonPath("$.today").value(10));
    asChild(get(API + "/play/maths/rounds/current").header(PlaySessionFilter.HEADER, trying))
        .andExpect(status().isNoContent());
    final String round = read(send(post(API + "/play/grammar/rounds")
        .header(PlaySessionFilter.HEADER, trying), "{}"), "$.roundId");
    send(post(API + "/play/grammar/answers").header(PlaySessionFilter.HEADER, trying), """
        {"roundId":"%s","position":0,"go":1,"showMe":true}""".formatted(round))
        .andExpect(status().isOk());

    assertThat(everythingAbout(child)).isEqualTo(before);
    mockMvc.perform(get(API + "/family").with(grownUp("a")))
        .andExpect(jsonPath("$.children", hasSize(1)));

    mockMvc.perform(post(API + "/play/sign-out").header(PlaySessionFilter.HEADER, trying))
        .andExpect(status().isNoContent());
    asChild(get(API + "/play/home").header(PlaySessionFilter.HEADER, trying))
        .andExpect(status().isUnauthorized());
    BrainwaveTestData.collections().forEach(name ->
        assertThat(mongo.template().getCollection(name).find()).as(name)
            .noneMatch(row -> row.toJson().contains("try:")));
    assertThat(everythingAbout(child)).isEqualTo(before);
    asChild(get(API + "/play/home").header(PlaySessionFilter.HEADER, pip))
        .andExpect(status().isOk());
  }

  private String rightAnswer(final String rounds, final String child) {
    final SkillRound round = mongo.template().findById(child, SkillRound.class, rounds);
    return round.items().getFirst().question().answer();
  }

  /** Every row but the sessions, whose last use moves whenever one is used. */
  private List<String> everythingAbout(final String child) {
    return BrainwaveTestData.collections().filter(name -> !name.equals("play_sessions")).sorted()
        .flatMap(name -> mongo.template().getCollection(name).find()
            .map(row -> name + row.toJson()).into(new ArrayList<>()).stream())
        .filter(row -> row.contains(child) && !row.contains("try:")).toList();
  }

  @Test
  void removingChildEndsCopyBeingPlayed() throws Exception {
    final String child = addPip("a");
    final String trying = tryAsPip("a", child);
    mockMvc.perform(delete(API + "/family/children/" + child).with(grownUp("a")))
        .andExpect(status().isOk());
    asChild(get(API + "/play/home").header(PlaySessionFilter.HEADER, trying))
        .andExpect(status().isUnauthorized());
    BrainwaveTestData.collections().filter(name -> !name.equals("removals"))
        .forEach(name -> assertThat(mongo.template().getCollection(name).find())
            .as(name).noneMatch(row -> row.toJson().contains(child)));
  }

  @Test
  void copyLeftOpenIsThrownAwayLater() throws Exception {
    final String child = addPip("a");
    tryAsPip("a", child);
    trials.sweep();
    assertThat(mongo.template().count(new Query(), Child.class)).as("still new").isEqualTo(2);
    mongo.template().updateMulti(new Query(), new Update().set("createdAt",
        Instant.now().minus(Duration.ofHours(13))), Child.class);
    trials.sweep();
    assertThat(mongo.template().findAll(Child.class)).extracting(Child::id)
        .containsExactly(child);
  }

  @Test
  void grownUpChoosesWhatComesNextAndSeesTheCurriculum() throws Exception {
    final String child = addPip("a");
    final String topic = API + "/family/children/" + child + "/topic";
    final String pip = signInPip(setUpLaptop("a"), child);
    for (final String wrong : List.of("{\"subject\":\"MATHS\",\"key\":\"y6-pie\"}",
        "{\"subject\":\"READING\",\"key\":\"x\"}", "{\"subject\":\"SPELLING\"}")) {
      send(put(topic).with(grownUp("a")), wrong).andExpect(status().isBadRequest());
    }
    send(put(topic).with(grownUp("b")), "{}").andExpect(status().isNotFound());
    send(put(topic).with(grownUp("a")), "{\"subject\":\"MATHS\",\"key\":\"y3-add\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.children[0].topic.name").value("Column adding"));
    asChild(get(API + "/play/home").header(PlaySessionFilter.HEADER, pip))
        .andExpect(jsonPath("$.topic.key").value("y3-add"));
    send(put(topic).with(grownUp("a")), "{}").andExpect(status().isOk())
        .andExpect(jsonPath("$.children[0].topic").isEmpty());

    mockMvc.perform(get(API + "/family/children/" + child + "/curriculum").with(grownUp("a")))
        .andExpect(status().isOk()).andExpect(jsonPath("$.maths.strands").isNotEmpty())
        .andExpect(jsonPath("$.grammar.strands").isNotEmpty())
        .andExpect(jsonPath("$.reading").isNotEmpty());
    mockMvc.perform(get(API + "/family/children/" + child + "/curriculum").with(grownUp("b")))
        .andExpect(status().isNotFound());
  }

  @Test
  void finishingTimeIsKeptAndHasToBeInTheEvening() throws Exception {
    final String child = addPip("a");
    for (final String bad : List.of("09:00", "15:59", "23:00", "18:60", "soon")) {
      send(put(API + "/family/children/" + child).with(grownUp("a")),
          PIP.replace("3}", "3,\"stopsAt\":\"" + bad + "\"}")).andExpect(status().isBadRequest());
    }
    send(put(API + "/family/children/" + child).with(grownUp("a")),
        PIP.replace("3}", "3,\"stopsAt\":\"19:30\"}")).andExpect(status().isOk())
        .andExpect(jsonPath("$.children[0].stopsAt").value("19:30"));
    send(put(API + "/family/children/" + child).with(grownUp("a")), PIP)
        .andExpect(status().isOk()).andExpect(jsonPath("$.children[0].stopsAt").isEmpty());
  }

  @Test
  void downloadHoldsTheirAnswersButNoSecretsAndCannotRunAsFormula() throws Exception {
    final String child = addPip("a");
    final String pip = signInPip(setUpLaptop("a"), child);
    final String round = read(send(post(API + "/play/rounds")
        .header(PlaySessionFilter.HEADER, pip), "{}"), "$.roundId");
    send(post(API + "/play/answers").header(PlaySessionFilter.HEADER, pip),
        answer(round, 0, 1, "=cmd")).andExpect(status().isOk());

    final String download = API + "/family/children/" + child + "/download";
    mockMvc.perform(get(download).with(grownUp("b"))).andExpect(status().isNotFound());
    final byte[] file = mockMvc.perform(get(download).with(grownUp("a")))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    final Map<String, String> held = new HashMap<>();
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        held.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    assertThat(held.get("answers.csv").lines()).hasSize(2);
    assertThat(held.get("answers.csv")).contains("\"Spelling\"", "\"'=cmd\"");
    assertThat(held.get("answers.csv").lines().skip(1)).allMatch(line -> !line.contains("list-"));
    assertThat(held.get("everything/details.json")).contains("Pip");
    assertThat(held.get("everything/attempts.json")).contains("=cmd");
    assertThat(held.keySet()).noneMatch(name -> name.contains("session"));
    assertThat(String.join("", held.values())).doesNotContain("pictureHash", "tokenHash");
    assertThat(ChildDownload.cell("-5")).isEqualTo("\"-5\"");
    assertThat(ChildDownload.cell("-x")).isEqualTo("\"'-x\"");
  }

  @Test
  void grownUpFixesSentenceButNotWithNonsense() throws Exception {
    send(put(API + "/family/words/minute").with(grownUp("a")),
        "{\"sentence\":\"Nothing here.\"}").andExpect(status().isBadRequest());
    send(put(API + "/family/words/minute").with(grownUp("a")),
        "{\"sentence\":\"Wait a minute for me.\"}").andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id=='minute')]", hasSize(0)));
    assertThat(mongo.template().findById("minute", Word.class).sentence())
        .isEqualTo("Wait a minute for me.");
    send(put(API + "/family/words/eight").with(grownUp("a")), "{\"verdict\":\"LEAVE_OUT\"}")
        .andExpect(status().isBadRequest());
  }

  @Test
  void checksWhatGrownUpsType() throws Exception {
    for (final String bad : List.of(PIP.replace("Pip", " "), PIP.replace("fox", "wolf"),
        PIP.replace("3}", "9}"))) {
      send(post(API + "/family/children").with(grownUp("a")), bad)
          .andExpect(status().isBadRequest());
    }
    final String child = addPip("a");
    send(post(API + "/family/children/" + child + "/words").with(grownUp("a")),
        "{\"words\":[\"<b>\"]}").andExpect(status().isBadRequest());
  }
}
