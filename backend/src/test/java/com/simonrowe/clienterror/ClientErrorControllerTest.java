package com.simonrowe.clienterror;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.simonrowe.AbstractIntegrationTest;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "coparent.enabled=true")
class ClientErrorControllerTest extends AbstractIntegrationTest {

  private static final String REPORT = """
      {"message":"Cannot read properties of undefined (reading 'name')",
       "stack":"TypeError: boom\\n    at Dashboard (coparent.js:1:2)",
       "componentStack":"\\n    at DashboardPage\\n    at OnboardingGuard",
       "path":"/invitations/accept?token=do-not-log-me",
       "userAgent":"Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X)"}
      """;

  @Test
  void acceptsReportsWithoutSessionBecauseCrashesHappenBeforeSignIn(final CapturedOutput output)
      throws Exception {
    mockMvc.perform(post(ClientErrorController.PATH)
            .contentType(MediaType.APPLICATION_JSON)
            .content(REPORT))
        .andExpect(status().isNoContent());

    assertThat(output.getOut())
        .contains("CoParent page crashed: path=/invitations/accept")
        .contains("Cannot read properties of undefined (reading 'name')")
        .contains("iPhone OS 18_7")
        .doesNotContain("do-not-log-me");
  }

  @Test
  void keepsTheRestOfCoparentBehindSession() throws Exception {
    mockMvc.perform(get("/api/coparent/families"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void dropsReportsPastTheBudgetButStillAnswers204(final CapturedOutput output) {
    final Bucket one = Bucket.builder()
        .addLimit(Bandwidth.builder().capacity(1).refillGreedy(1, Duration.ofHours(1)).build())
        .build();
    final ClientErrorController controller = new ClientErrorController(one);
    final ClientErrorReport report =
        new ClientErrorReport("budget-check", null, null, "/dashboard", null);

    assertThat(controller.report(report).getStatusCode().value()).isEqualTo(204);
    assertThat(controller.report(report).getStatusCode().value()).isEqualTo(204);

    final String out = output.getOut();
    assertThat(out.indexOf("budget-check")).isNotNegative();
    assertThat(out.indexOf("budget-check")).isEqualTo(out.lastIndexOf("budget-check"));
  }

  @Test
  void answers204ToAnEmptyBody() {
    assertThat(new ClientErrorController().report(null).getStatusCode().value()).isEqualTo(204);
  }
}
