package com.simonrowe.dashboard;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Endpoint latency for the admin dashboard.
 *
 * @param enabled whether requests are timed and stored at all
 * @param modelBacked routes that wait on a language model, as {@code METHOD /route/template}.
 *     They are slow by design, so the dashboard lists them apart instead of letting a 30-second
 *     summary rank as the worst endpoint on the site. {@code AdminDashboardControllerTest}
 *     fails if an entry stops matching a real route.
 */
@ConfigurationProperties("dashboard.latency")
public record LatencyProperties(boolean enabled, List<String> modelBacked) {

  /**
   * Applies defaults.
   *
   * @param enabled whether requests are timed
   * @param modelBacked the slow-by-design routes
   */
  public LatencyProperties {
    modelBacked = modelBacked == null ? List.of() : List.copyOf(modelBacked);
  }

  /**
   * Whether a route waits on a model.
   *
   * @param method the HTTP method
   * @param uri the route template
   * @return true when it is configured as model-backed
   */
  public boolean isModelBacked(final String method, final String uri) {
    return modelBacked.contains(method + " " + uri);
  }
}
