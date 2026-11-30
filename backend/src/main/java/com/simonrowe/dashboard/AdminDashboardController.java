package com.simonrowe.dashboard;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The admin dashboard's panels, one endpoint each so a slow or failing source never holds up
 * the others.
 *
 * <p>Under {@code /api/admin/**}, which {@code SecurityConfig} gates on the admin role.
 */
@RestController
@RequestMapping("/api/admin/dashboard")
public class AdminDashboardController {

  static final int MAX_DAYS = 120;
  static final int MAX_WEEKS = 52;
  static final int MAX_LATENCY_DAYS = 30;
  static final int MAX_THEME_DAYS = 365;

  private final UptimeService uptimeService;
  private final DependencyTrackReader dependencyTrackReader;
  private final ContentFlowService contentFlowService;
  private final LatencyService latencyService;
  private final ThemeReportService themeReportService;

  /**
   * Creates the controller.
   *
   * @param uptimeService the uptime panel
   * @param dependencyTrackReader the vulnerabilities panel
   * @param contentFlowService the reading panel
   * @param latencyService the latency panel
   * @param themeReportService the themes panel
   */
  public AdminDashboardController(
      final UptimeService uptimeService,
      final DependencyTrackReader dependencyTrackReader,
      final ContentFlowService contentFlowService,
      final LatencyService latencyService,
      final ThemeReportService themeReportService) {
    this.uptimeService = uptimeService;
    this.dependencyTrackReader = dependencyTrackReader;
    this.contentFlowService = contentFlowService;
    this.latencyService = latencyService;
    this.themeReportService = themeReportService;
  }

  /**
   * What the articles listened to and summarised were about.
   *
   * @param days how far back, clamped to 1..365
   * @return the report
   */
  @GetMapping("/themes")
  public ThemeReport themes(@RequestParam(defaultValue = "30") final int days) {
    return themeReportService.report(Math.clamp(days, 1, MAX_THEME_DAYS));
  }

  /**
   * Uptime per public hostname, one cell per day.
   *
   * @param days how many days back, clamped to 1..120 (the probe results live 120 days)
   * @return the report
   */
  @GetMapping("/uptime")
  public UptimeReport uptime(@RequestParam(defaultValue = "90") final int days) {
    return uptimeService.report(Math.clamp(days, 1, MAX_DAYS));
  }

  /**
   * Findings per Dependency-Track project and the portfolio trend.
   *
   * @return the report; a Dependency-Track failure is in its status, not an error response
   */
  @GetMapping("/vulnerabilities")
  public VulnerabilityReport vulnerabilities() {
    return dependencyTrackReader.read();
  }

  /**
   * Timed routes over the window, slowest first.
   *
   * @param days how many days back, clamped to 1..30 (the timings live 30 days)
   * @return the report
   */
  @GetMapping("/latency")
  public LatencyReport latency(@RequestParam(defaultValue = "7") final int days) {
    return latencyService.report(Math.clamp(days, 1, MAX_LATENCY_DAYS));
  }

  /**
   * Articles arrived, summarised and listened to per week.
   *
   * @param weeks how many weeks back, clamped to 1..52
   * @return the report
   */
  @GetMapping("/content-flow")
  public ContentFlowReport contentFlow(@RequestParam(defaultValue = "12") final int weeks) {
    return contentFlowService.weekly(Math.clamp(weeks, 1, MAX_WEEKS));
  }
}
