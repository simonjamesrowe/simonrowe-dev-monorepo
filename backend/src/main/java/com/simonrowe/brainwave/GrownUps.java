package com.simonrowe.brainwave;

import static com.simonrowe.auth.SecurityConfig.ADMIN_ROLE;

import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Works out which family a signed-in grown-up belongs to, and whether they own it. */
@Service
public class GrownUps {

  private final MongoTemplate mongo;
  private final String emailClaim;
  private final Clock clock;

  /**
   * Makes the check.
   *
   * @param emailClaim CoParent's: helpers sign in with the account they already have there. Auth0
   *     adds it only once the address is verified, which is what makes it safe to trust.
   */
  public GrownUps(final BrainwaveMongo mongo,
      @Value("${coparent.auth0-email-claim}") final String emailClaim, final Clock clock) {
    this.mongo = mongo.template();
    this.emailClaim = emailClaim;
    this.clock = clock;
  }

  GrownUp find(final JwtAuthenticationToken signedIn) {
    final String subject = signedIn.getToken().getSubject();
    final String claimed = signedIn.getToken().getClaimAsString(emailClaim);
    final String email = claimed == null ? null : claimed.strip().toLowerCase(Locale.ROOT);
    final Family owned =
        mongo.findOne(Query.query(Criteria.where("ownerSubject").is(subject)), Family.class);
    if (owned != null) {
      if (email != null && !email.equals(owned.ownerEmail())) {
        mongo.updateFirst(WordLibrary.byId(owned.id()), new Update().set("ownerEmail", email),
            Family.class);
      }
      return GrownUp.ofOwner(owned);
    }
    final Helper helper = email == null ? null
        : mongo.findOne(Query.query(Criteria.where("email").is(email)), Helper.class);
    if (helper != null) {
      final String today = SchoolDay.today(clock).toString();
      if (!today.equals(helper.seenOn())) {
        mongo.updateFirst(WordLibrary.byId(helper.id()), new Update().set("seenOn", today),
            Helper.class);
      }
      return GrownUp.ofHelper(helper);
    }
    if (signedIn.getAuthorities().stream()
        .noneMatch(held -> ("ROLE_" + ADMIN_ROLE).equals(held.getAuthority()))) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN,
          "This account can’t open this game.");
    }
    return GrownUp.ofOwner(newFamily(subject));
  }

  /** Whether somebody could open this family's pages. It only looks, and lets nobody in. */
  boolean opens(final String familyId, final String subject, final String email) {
    return mongo.exists(WordLibrary.byId(familyId).addCriteria(
        Criteria.where("ownerSubject").is(subject)), Family.class)
        || email != null && mongo.exists(Query.query(Criteria.where("familyId").is(familyId)
            .and("email").is(email.strip().toLowerCase(Locale.ROOT))), Helper.class);
  }

  /** The owner's family, made the first time they open the app. */
  private Family newFamily(final String subject) {
    // One database update, so two tabs opened together still make one family.
    return mongo.findAndModify(Query.query(Criteria.where("ownerSubject").is(subject)),
        new Update().setOnInsert("_id", UUID.randomUUID().toString())
            .setOnInsert("createdAt", clock.instant()),
        FindAndModifyOptions.options().upsert(true).returnNew(true), Family.class);
  }
}
