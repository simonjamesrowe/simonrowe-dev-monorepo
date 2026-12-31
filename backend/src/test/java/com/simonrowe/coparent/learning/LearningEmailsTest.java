package com.simonrowe.coparent.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.BrainwaveMongo;
import com.simonrowe.brainwave.BrainwaveTestData;
import com.simonrowe.brainwave.LearningReports;
import com.simonrowe.coparent.ViewerTestFamily;
import com.simonrowe.coparent.config.CoparentProperties;
import com.simonrowe.coparent.model.LearningEmail;
import com.simonrowe.coparent.persistence.ChildRepository;
import com.simonrowe.coparent.persistence.FamilyRepository;
import com.simonrowe.coparent.persistence.FamilyViewerRepository;
import com.simonrowe.coparent.persistence.InvitationRepository;
import com.simonrowe.coparent.persistence.ParentRepository;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Properties;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;

/** Who gets the Sunday email, how often, and what it says. */
@TestPropertySource(properties = "coparent.enabled=true")
class LearningEmailsTest extends AbstractIntegrationTest {

  @Autowired
  @Qualifier("coparentMongoTemplate")
  private MongoTemplate mongo;
  @Autowired
  private BrainwaveMongo game;
  @Autowired
  private InvitationRepository invitations;
  @Autowired
  private LearningReports reports;
  @Autowired
  private ChildRepository children;
  @Autowired
  private FamilyRepository families;
  @Autowired
  private ParentRepository parents;
  @Autowired
  private FamilyViewerRepository viewers;

  private final JavaMailSender sender = mock(JavaMailSender.class);
  private ViewerTestFamily family;

  @BeforeEach
  void robinIsLinkedAndGrandmaCanSeeThem() throws Exception {
    clean();
    when(sender.createMimeMessage())
        .thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
    family = ViewerTestFamily.create(mockMvc, invitations);
    family.addViewer("grandma", false, false);
    BrainwaveTestData.linkedChild(game.template(), family.childId);
  }

  @AfterEach
  void clean() {
    ViewerTestFamily.clean(mongo);
    mongo.remove(new Query(), LearningEmail.class);
    BrainwaveTestData.empty(game.template());
  }

  private void play() {
    BrainwaveTestData.spelt(game.template(), LocalDate.now(ZoneId.of("Europe/London")));
  }

  private LearningEmails emails(final boolean on, final Clock clock) {
    final CoparentProperties properties = new CoparentProperties(true, "c",
        "https://family.example", "claim", "noreply@example.com", on, "s", null);
    return new LearningEmails(reports, children, families, parents, viewers,
        new LearningMailer(sender, properties), properties, mongo, clock);
  }

  private void run() {
    emails(true, Clock.systemUTC()).send();
  }

  private List<String> sentTo() throws Exception {
    final ArgumentCaptor<MimeMessage> messages = ArgumentCaptor.forClass(MimeMessage.class);
    verify(sender, atLeast(0)).send(messages.capture());
    return messages.getAllValues().stream().map(message -> {
      try {
        return message.getAllRecipients()[0].toString();
      } catch (jakarta.mail.MessagingException exception) {
        throw new IllegalStateException(exception);
      }
    }).toList();
  }

  @Test
  void everyoneWhoSeesTheChildGetsOneEachWeek() throws Exception {
    play();
    run();
    run();
    assertThat(sentTo()).containsExactlyInAnyOrder("alice@example.com", "bob@example.com",
        "grandma@example.com");
    emails(true, Clock.offset(Clock.systemUTC(), Duration.ofDays(7))).send();
    assertThat(sentTo()).hasSize(6);
  }

  @Test
  void nobodyIsSentOneTheyTurnedOffOrAfterLeaving() throws Exception {
    play();
    mongo.insert(new LearningEmail(new ObjectId(family.bobId), new ObjectId(family.familyId),
        true, null));
    mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
        .post("/api/coparent/families/" + family.familyId + "/viewers/leave")
        .with(ViewerTestFamily.user("grandma")));
    run();
    assertThat(sentTo()).containsExactly("alice@example.com");
  }

  @Test
  void nothingIsSentForWeekNobodyPlayedOrWithEmailOff() throws Exception {
    run();
    play();
    emails(false, Clock.systemUTC()).send();
    verify(sender, never()).send(any(MimeMessage.class));
  }

  @Test
  void oneThatFailedIsTriedAgainNextHour() throws Exception {
    play();
    doThrow(new MailSendException("no")).when(sender).send(any(MimeMessage.class));
    run();
    doNothing().when(sender).send(any(MimeMessage.class));
    run();
    run();
    assertThat(sentTo()).hasSize(6);
  }

  @Test
  void saysHowTheWeekWentAndHowToStopIt() throws Exception {
    play();
    run();
    final ArgumentCaptor<MimeMessage> messages = ArgumentCaptor.forClass(MimeMessage.class);
    verify(sender, atLeast(1)).send(messages.capture());
    final MimeMessage message = messages.getValue();
    assertThat(message.getSubject()).isEqualTo("Robin’s week");
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    message.writeTo(out);
    assertThat(new String(jakarta.mail.internet.MimeUtility.decode(
        new ByteArrayInputStream(out.toByteArray()), "quoted-printable").readAllBytes(),
        StandardCharsets.UTF_8)).contains("https://family.example/learning",
            "1 question, 1 right first time. Knows <strong>1 more spelling</strong>",
            "Knows 1 more spelling than", "Robin’s come on Friday", "turn off")
        .doesNotContain("Pip", "**", "allergy");
  }
}
