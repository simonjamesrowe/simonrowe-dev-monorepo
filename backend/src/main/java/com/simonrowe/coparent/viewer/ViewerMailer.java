package com.simonrowe.coparent.viewer;

import com.simonrowe.coparent.config.CoparentProperties;
import com.simonrowe.coparent.model.FamilyViewer;
import com.simonrowe.coparent.model.Parent;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Tells the other parent that someone was invited to view the family, so neither parent can
 * open the family to their own relatives without the other knowing. Best-effort, like every
 * CoParent mailer: a failed send is logged, never thrown.
 */
@Component
public class ViewerMailer {

  private static final Logger LOG = LoggerFactory.getLogger(ViewerMailer.class);

  private final JavaMailSender mailSender;
  private final CoparentProperties properties;

  public ViewerMailer(final JavaMailSender mailSender, final CoparentProperties properties) {
    this.mailSender = mailSender;
    this.properties = properties;
  }

  /** The other parent learns who was invited, by whom, and what they will see. */
  public void invited(final Parent to, final Parent from, final FamilyViewer viewer) {
    if (!properties.emailEnabled() || to.email() == null || to.email().isBlank()) {
      return;
    }
    final String who = viewer.relationship() == null
        ? viewer.fullName() : "%s (%s)".formatted(viewer.fullName(), viewer.relationship());
    final SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(properties.emailFrom());
    message.setTo(to.email());
    message.setSubject("%s invited %s to view the family on CoParent"
        .formatted(firstName(from), viewer.fullName()));
    message.setText("""
        %s invited %s to view the family on CoParent.

        They will see the calendar, including who has the children each day, the children's
        names and school, how they are getting on in the learning game if it is linked, and the
        family's contacts%s. They will not see expenses, messages or schedule change requests,
        and cannot change anything.

        If you did not agree to this, you can remove them: %s/settings
        """.formatted(firstName(from), who, extras(viewer.grants()), properties.appUrl()));
    try {
      mailSender.send(message);
    } catch (MailException exception) {
      LOG.warn("CoParent viewer notice for family {} was not sent", viewer.familyId());
    }
  }

  private static String extras(final FamilyViewer.Grants grants) {
    final List<String> parts = new ArrayList<>();
    if (grants.medicalNotes()) {
      parts.add("the children's medical notes");
    }
    if (grants.sharedDocuments()) {
      parts.add("documents a parent shares with them");
    }
    return parts.isEmpty() ? "" : ", and " + String.join(" and ", parts);
  }

  private static String firstName(final Parent parent) {
    final String name = parent.fullName() == null ? "" : parent.fullName().trim();
    final int space = name.indexOf(' ');
    return space > 0 ? name.substring(0, space) : name.isEmpty() ? "A parent" : name;
  }
}
