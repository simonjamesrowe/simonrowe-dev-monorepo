package com.simonrowe.brainwave;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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

/** Emails the grown-up on the evening school words were due if nobody has added them yet. */
@Component
public class ScanReminder {

  private static final int RECENT_DAYS = 3;
  private static final Logger LOG = LoggerFactory.getLogger(ScanReminder.class);

  private final MongoTemplate mongo;
  private final JavaMailSender mail;
  private final BrainwaveProperties properties;
  private final Clock clock;

  public ScanReminder(final BrainwaveMongo mongo, final JavaMailSender mail,
      final BrainwaveProperties properties, final Clock clock) {
    this.mongo = mongo.template();
    this.mail = mail;
    this.properties = properties;
    this.clock = clock;
  }

  @Scheduled(cron = "${brainwave.reminder-cron:0 0 18 * * *}", zone = "Europe/London")
  void remind() {
    if (!properties.enabled() || !properties.emailEnabled()) {
      return;
    }
    final LocalDate today = SchoolDay.today(clock);
    final Map<String, List<Child>> waiting = mongo.find(
        Query.query(Criteria.where("scanDay").is(today.getDayOfWeek())), Child.class).stream()
        .filter(child -> !mongo.exists(addedFor(child, today), WordSet.class))
        .collect(Collectors.groupingBy(Child::familyId));
    waiting.forEach((familyId, children) -> {
      final Family family = mongo.findById(familyId, Family.class);
      if (family != null && family.reminderEmail() != null) {
        send(family.reminderEmail(), children.stream().map(Child::nickname)
            .sorted().collect(Collectors.joining(" and ")));
      }
    });
  }

  /** The words for the week they were due on this day, if anybody has added them. */
  static Query addedFor(final Child child, final LocalDate due) {
    return Query.query(Criteria.where("childId").is(child.id())
        .and("addedOn").gt(due.minusDays(RECENT_DAYS).toString()));
  }

  private void send(final String to, final String names) {
    final SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(properties.emailFrom());
    message.setTo(to);
    message.setSubject("This week's spellings for " + names);
    message.setText("""
        This week's school words for %s have not been added yet.

        Take a photo of the spelling book here: %s/grown-ups

        Until then the game carries on with words to go over and new ones.
        """.formatted(names, properties.appUrl()));
    try {
      mail.send(message);
    } catch (MailException exception) {
      LOG.warn("A Brainwave spelling reminder was not sent: {}", exception.getMessage());
    }
  }
}
