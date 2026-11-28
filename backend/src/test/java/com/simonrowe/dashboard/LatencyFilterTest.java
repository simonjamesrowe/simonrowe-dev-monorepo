package com.simonrowe.dashboard;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

class LatencyFilterTest {

  private final LatencyRecorder recorder = mock(LatencyRecorder.class);
  private final LatencyFilter filter = new LatencyFilter(recorder);

  /** A chain standing in for Spring MVC: it matches a route template and answers a status. */
  private static FilterChain matching(final String pattern, final int status) {
    return (request, response) -> {
      if (pattern != null) {
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, pattern);
      }
      ((MockHttpServletResponse) response).setStatus(status);
    };
  }

  @Test
  void recordsTheRouteTemplateNotTheRawPath() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/news/abc/summary");

    filter.doFilter(request, new MockHttpServletResponse(),
        matching("/api/news/{articleId}/summary", 200));

    verify(recorder).record(eq("GET"), eq("/api/news/{articleId}/summary"), anyDouble(),
        eq(false));
  }

  @Test
  void fiveHundredIsAnError() throws Exception {
    filter.doFilter(new MockHttpServletRequest("GET", "/api/news"),
        new MockHttpServletResponse(), matching("/api/news", 503));

    verify(recorder).record(eq("GET"), eq("/api/news"), anyDouble(), eq(true));
  }

  @Test
  void requestThatThrowsIsAnErrorAndTheExceptionStillPropagates() {
    FilterChain throwing = (request, response) -> {
      request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/news");
      throw new ServletException("boom");
    };

    assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/api/news"),
        new MockHttpServletResponse(), throwing)).isInstanceOf(ServletException.class);

    verify(recorder).record(eq("GET"), eq("/api/news"), anyDouble(), eq(true));
  }

  @Test
  void unmatchedPathsAndExcludedRoutesAreNotCounted() throws Exception {
    filter.doFilter(new MockHttpServletRequest("GET", "/wp-login.php"),
        new MockHttpServletResponse(), matching(null, 404));
    filter.doFilter(new MockHttpServletRequest("GET", "/ws/chat"),
        new MockHttpServletResponse(), matching("/ws/**", 101));
    filter.doFilter(new MockHttpServletRequest("GET", "/error"),
        new MockHttpServletResponse(), matching("/error", 500));

    verify(recorder, never()).record(anyString(), anyString(), anyDouble(), anyBoolean());
  }
}
