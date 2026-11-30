package com.simonrowe.dashboard;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.mongodb.core.MongoTemplate;

/** Binds the dashboard's settings, and times requests when latency is switched on. */
@Configuration
@EnableConfigurationProperties({DashboardProperties.class, LatencyProperties.class,
    ThemeProperties.class})
public class DashboardConfiguration {

  /**
   * Collects request timings.
   *
   * @param mongoTemplate where hours are written
   * @param clock the time source
   * @return the recorder
   */
  @Bean
  @ConditionalOnProperty(name = "dashboard.latency.enabled", havingValue = "true")
  public LatencyRecorder latencyRecorder(final MongoTemplate mongoTemplate, final Clock clock) {
    return new LatencyRecorder(mongoTemplate, clock);
  }

  /**
   * Times every request, ahead of the security chain so authentication is part of the time.
   *
   * @param recorder where timings go
   * @return the registration
   */
  @Bean
  @ConditionalOnProperty(name = "dashboard.latency.enabled", havingValue = "true")
  public FilterRegistrationBean<LatencyFilter> latencyFilter(final LatencyRecorder recorder) {
    FilterRegistrationBean<LatencyFilter> registration =
        new FilterRegistrationBean<>(new LatencyFilter(recorder));
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
    registration.addUrlPatterns("/*");
    return registration;
  }
}
