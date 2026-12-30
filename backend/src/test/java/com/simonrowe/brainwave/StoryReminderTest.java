package com.simonrowe.brainwave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.brainwave.Story.Status;
import java.time.DayOfWeek;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** The email asking a grown-up to read more stories. */
class StoryReminderTest extends AbstractIntegrationTest {

  private static final Instant NOW = Instant.parse("2027-01-09T10:00:00Z");

  @Autowired
  private BrainwaveMongo brainwave;

  private final JavaMailSender mail = mock(JavaMailSender.class);
  private MongoTemplate mongo;
  private StoryShelf shelf;
  private StoryReminder reminder;

  @BeforeEach
  void setUp() {
    mongo = brainwave.template();
    BrainwaveTestData.empty(mongo);
    StoryBook.seed(mongo, NOW);
    mongo.insert(new Family("family", "owner", "parent@example.com", NOW));
    mongo.insert(new Child("ziggy", "family", "Ziggy", "owl", 6, "x", DayOfWeek.MONDAY, NOW));
    shelf = new StoryShelf(brainwave);
    reminder = new StoryReminder(brainwave, shelf, mail, new BrainwaveProperties(true, "x", "x",
        "m", true, 1, 1, "https://brainwave.example", "from@example.com", true));
  }

  private void approve(final int stories) {
    shelf.all(java.util.List.of()).stream().filter(story -> story.band().equals("5-6"))
        .limit(stories).forEach(story -> shelf.decide(story.id(), Status.APPROVED));
  }

  @Test
  void asksWhenChildIsRunningShortAndSomeAreWaiting() {
    approve(3);
    reminder.remind();

    final ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.captor();
    verify(mail).send(sent.capture());
    assertThat(sent.getValue().getTo()).containsExactly("parent@example.com");
    assertThat(sent.getValue().getText()).contains("Ziggy: 1 week of new stories left",
        "17 waiting", "https://brainwave.example/grown-ups/stories");
  }

  @Test
  void saysNothingWhenThereIsPlentyOrNothingToRead() {
    approve(9);
    reminder.remind();
    mongo.updateMulti(new org.springframework.data.mongodb.core.query.Query(),
        new org.springframework.data.mongodb.core.query.Update()
            .set("status", Status.LEFT_OUT), Story.class);
    reminder.remind();

    verify(mail, never()).send(any(SimpleMailMessage.class));
  }
}
