package com.simonrowe.brainwave;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Emails the grown-up once a week while a child is running short of new stories and there are
 * some waiting to be read. With none waiting there is nothing they could do, so it says nothing.
 */
@Component
public class StoryReminder {

  private static final Logger LOG = LoggerFactory.getLogger(StoryReminder.class);

  private final MongoTemplate mongo;
  private final StoryShelf shelf;
  private final JavaMailSender mail;
  private final BrainwaveProperties properties;

  public StoryReminder(final BrainwaveMongo mongo, final StoryShelf shelf,
      final JavaMailSender mail, final BrainwaveProperties properties) {
    this.mongo = mongo.template();
    this.shelf = shelf;
    this.mail = mail;
    this.properties = properties;
  }

  @Scheduled(cron = "${brainwave.story-reminder-cron:0 0 10 * * SAT}", zone = "Europe/London")
  void remind() {
    if (!properties.enabled() || !properties.emailEnabled()) {
      return;
    }
    mongo.find(Query.query(Criteria.where("reminderEmail").ne(null)), Family.class)
        .forEach(this::remind);
  }

  private void remind(final Family family) {
    final StringBuilder low = new StringBuilder();
    mongo.find(Query.query(Criteria.where("familyId").is(family.id())), Child.class)
        .forEach(child -> {
          final int weeks = shelf.weeksLeft(child);
          final long waiting = shelf.waitingFor(child);
          if (weeks < StoryShelf.LOW_WEEKS && waiting > 0) {
            low.append("%s: %s. %d waiting to be checked.%n".formatted(child.nickname(),
                weeks == 0 ? "less than a week of new stories left"
                    : weeks == 1 ? "1 week of new stories left"
                    : weeks + " weeks of new stories left", waiting));
          }
        });
    if (low.isEmpty()) {
      return;
    }
    final SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(properties.emailFrom());
    message.setTo(family.reminderEmail());
    message.setSubject("Stories to check");
    message.setText("""
        %s
        Each takes about three minutes to read: %s/grown-ups/stories

        Until then the children carry on with stories they have read before, and new questions.
        """.formatted(low, properties.appUrl()));
    try {
      mail.send(message);
    } catch (MailException exception) {
      LOG.warn("A story reminder was not sent: {}", exception.getMessage());
    }
  }
}
