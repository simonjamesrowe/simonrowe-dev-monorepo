package com.simonrowe.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.simonrowe.AbstractIntegrationTest;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;

/**
 * Latency switched on in a real context: the filter is registered, sees the route template
 * Spring MVC matched, and the recorder stores it. The unit tests stand in for MVC; this is the
 * proof that the attribute they fake is the one a real request carries.
 */
@TestPropertySource(properties = "dashboard.latency.enabled=true")
class LatencyEndToEndTest extends AbstractIntegrationTest {

  @Autowired
  private LatencyRecorder recorder;

  @Autowired
  private MongoTemplate mongoTemplate;

  @BeforeEach
  @AfterEach
  void clean() {
    mongoTemplate.getCollection(LatencyHour.COLLECTION).drop();
  }

  @Test
  void realRequestIsStoredUnderItsRouteTemplate() throws Exception {
    mockMvc.perform(get("/api/admin/dashboard/latency").param("days", "3")
            .with(jwt().jwt(j -> j.subject("owner"))
                .authorities(new SimpleGrantedAuthority("ROLE_DEV_PORTAL_ADMIN"))))
        .andExpect(status().isOk());

    recorder.flush(Instant.now().plusSeconds(60));

    List<LatencyHour> stored = mongoTemplate.findAll(LatencyHour.class);
    assertThat(stored).extracting(LatencyHour::uri).contains("/api/admin/dashboard/latency");
    assertThat(stored).filteredOn(h -> h.uri().equals("/api/admin/dashboard/latency"))
        .allSatisfy(h -> {
          assertThat(h.method()).isEqualTo("GET");
          assertThat(h.count()).isEqualTo(1);
        });
  }
}
