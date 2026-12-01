package com.simonrowe.coparent.contact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** The checks a phone number, email and website pass before a contact is kept. */
class FamilyContactServiceValidationTest {

  @Test
  void acceptsPhoneNumbersAsPeopleWriteThem() {
    assertThat(FamilyContactService.phone("+44 (0)20 7946 0000")).isEqualTo("+44 (0)20 7946 0000");
    assertThat(FamilyContactService.phone("07700.900.123")).isEqualTo("07700.900.123");
    assertThat(FamilyContactService.phone("999")).isEqualTo("999");
  }

  @Test
  void refusesPhoneNumbersThatAreNotNumbers() {
    for (final String bad : new String[] {"12", "call me", "0123 ext 4", "0".repeat(31)}) {
      assertThatThrownBy(() -> FamilyContactService.phone(bad)).as(bad)
          .isInstanceOf(ResponseStatusException.class);
    }
  }

  @Test
  void acceptsOrdinaryEmailAddressesAndRefusesOthers() {
    assertThat(FamilyContactService.email("office+year3@school.example.co.uk"))
        .isEqualTo("office+year3@school.example.co.uk");
    for (final String bad : new String[] {"office", "@school.example", "a@b", "a@b.",
        "a@@b.example", "a b@c.example", "a@b.example?subject=x", "a@.example"}) {
      assertThatThrownBy(() -> FamilyContactService.email(bad)).as(bad)
          .isInstanceOf(ResponseStatusException.class);
    }
  }

  @Test
  void websitesAreHttpOrHttpsWithHostDecidedByParsing() {
    assertThat(FamilyContactService.website("club.example/u9")).isEqualTo("https://club.example/u9");
    assertThat(FamilyContactService.website("http://club.example")).isEqualTo("http://club.example");
    assertThat(FamilyContactService.website(" ")).isNull();
    for (final String bad : new String[] {"javascript:alert(1)", "ftp://club.example",
        "https://user@club.example", "https://club example", "https://\\\\evil.example",
        "localhost", "data:text/html,hi"}) {
      assertThatThrownBy(() -> FamilyContactService.website(bad)).as(bad)
          .isInstanceOf(ResponseStatusException.class);
    }
  }

  @Test
  void checksStayCheapOnHugeInput() {
    final String huge = "1".repeat(200_000);
    assertThatThrownBy(() -> FamilyContactService.phone(huge))
        .isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> FamilyContactService.email(huge + "@x.example"))
        .isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> FamilyContactService.website(huge))
        .isInstanceOf(ResponseStatusException.class);
  }
}
