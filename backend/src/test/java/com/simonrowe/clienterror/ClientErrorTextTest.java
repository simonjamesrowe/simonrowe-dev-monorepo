package com.simonrowe.clienterror;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ClientErrorTextTest {

  @Test
  void flattensLineBreaksSoReportsCannotForgeLogLines() {
    final String forged = "boom\r\n2026-12-07 WARN  something else entirely\ttab";

    assertThat(ClientErrorText.clean(forged, 500))
        .isEqualTo("boom 2026-12-07 WARN something else entirely tab")
        .doesNotContain("\n", "\r", "\t");
  }

  @Test
  void cutsTextToItsBudgetAndSaysSo() {
    assertThat(ClientErrorText.clean("abcdefghij", 4)).isEqualTo("abcd…");
    assertThat(ClientErrorText.clean("abcd", 4)).isEqualTo("abcd");
  }

  @Test
  void reportsMissingOrBlankTextAsDash() {
    assertThat(ClientErrorText.clean(null, 10)).isEqualTo("-");
    assertThat(ClientErrorText.clean(" \n\t ", 10)).isEqualTo("-");
  }

  @Test
  void boundsAnUnboundedInputWithoutWorkingThroughAllOfIt() {
    final String huge = "ab\n".repeat(100_000);

    final String cleaned = ClientErrorText.clean(huge, 3000);

    assertThat(cleaned).hasSizeLessThanOrEqualTo(3001).endsWith("…").doesNotContain("\n");
  }

  @Test
  void dropsTheQueryAndFragmentBecauseTheyCanCarryInvitationTokens() {
    assertThat(ClientErrorText.path("/invitations/accept?token=secret#frag"))
        .isEqualTo("/invitations/accept");
    assertThat(ClientErrorText.path("/calendar#today?x=1")).isEqualTo("/calendar");
    assertThat(ClientErrorText.path("/dashboard")).isEqualTo("/dashboard");
  }

  @Test
  void reportsAnythingThatIsNotPathAsDash() {
    assertThat(ClientErrorText.path("https://evil.example/x")).isEqualTo("-");
    assertThat(ClientErrorText.path(null)).isEqualTo("-");
  }
}
