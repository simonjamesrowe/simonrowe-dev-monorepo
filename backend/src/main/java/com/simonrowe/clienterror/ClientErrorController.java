package com.simonrowe.clienterror;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Writes a CoParent page crash to the backend log, so it reaches Loki. Before this a crash left a
 * blank page and no trace anywhere: on 2026-12-07 an iPhone loaded every script and then made no
 * further request, and nothing said why.
 *
 * <p>The path sits under {@code /api/coparent/} only because that is the one API prefix the
 * CoParent hostname proxies, so the report is same-origin and needs no CORS preflight. The class
 * is deliberately outside {@code com.simonrowe.coparent}: it is not a family endpoint, and the
 * family-permission checks that cover that package do not apply. It is open without a session
 * ({@code SecurityConfig}), because a crash before sign-in is exactly what it must catch.
 *
 * <p>Being public, it is metered by one bucket for everyone. A per-address bucket would mean
 * nothing here: no visitor address reaches the backend, so every caller already shares one.
 * Reports past the budget are dropped quietly and the caller is still told 204, so a flood costs
 * at most {@value #REPORTS_PER_MINUTE} short log lines a minute.
 */
@RestController
public class ClientErrorController {

  static final String PATH = "/api/coparent/client-errors";
  static final int REPORTS_PER_MINUTE = 10;

  private static final Logger log = LoggerFactory.getLogger(ClientErrorController.class);
  private static final String LOG_FORMAT =
      "CoParent page crashed: path={} message=\"{}\" ua=\"{}\" stack=\"{}\" components=\"{}\"";

  private final Bucket bucket;

  @Autowired
  public ClientErrorController() {
    this(Bucket.builder()
        .addLimit(Bandwidth.builder()
            .capacity(REPORTS_PER_MINUTE)
            .refillGreedy(REPORTS_PER_MINUTE, Duration.ofMinutes(1))
            .build())
        .build());
  }

  ClientErrorController(final Bucket bucket) {
    this.bucket = bucket;
  }

  /** Logs one crash report, or drops it once the minute's budget is spent. Always 204. */
  @PostMapping(PATH)
  public ResponseEntity<Void> report(
      @RequestBody(required = false) final ClientErrorReport report) {
    if (report != null && bucket.tryConsume(1)) {
      log.warn(LOG_FORMAT,
          ClientErrorText.path(report.path()),
          ClientErrorText.clean(report.message(), 500),
          ClientErrorText.clean(report.userAgent(), 300),
          ClientErrorText.clean(report.stack(), 3000),
          ClientErrorText.clean(report.componentStack(), 1500));
    }
    return ResponseEntity.noContent().build();
  }
}
