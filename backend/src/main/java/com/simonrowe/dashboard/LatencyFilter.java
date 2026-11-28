package com.simonrowe.dashboard;

import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Times each request against the route template Spring matched, and hands it to
 * {@link LatencyRecorder}.
 *
 * <p>Registered ahead of the security chain, so a request's time includes authentication. The
 * template is read after the chain returns, because only the handler mapping knows it. A
 * request no route matched (scanners, 404s) has no template and is not counted, since its
 * raw path is unbounded and could carry anything.
 */
public class LatencyFilter extends OncePerRequestFilter {

  /**
   * Not counted: the management endpoints (their own port, polled by health checks), Spring's
   * error dispatch, and the chat WebSocket, whose "request" is a socket held open for minutes.
   * Chat latency is in Langfuse.
   */
  static final List<String> EXCLUDED_PREFIXES = List.of("/actuator", "/error", "/ws");

  private final LatencyRecorder recorder;

  /**
   * Creates the filter.
   *
   * @param recorder where timings go
   */
  public LatencyFilter(final LatencyRecorder recorder) {
    this.recorder = recorder;
  }

  @Override
  protected void doFilterInternal(final HttpServletRequest request,
      final HttpServletResponse response, final FilterChain chain)
      throws ServletException, IOException {
    long start = System.nanoTime();
    boolean threw = true;
    try {
      chain.doFilter(request, response);
      threw = false;
    } finally {
      if (!threw && request.isAsyncStarted()) {
        request.getAsyncContext().addListener(new Completion(request, response, start));
      } else {
        record(request, response, start, threw);
      }
    }
  }

  private void record(final HttpServletRequest request, final HttpServletResponse response,
      final long start, final boolean threw) {
    Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
    if (!(pattern instanceof String uri) || uri.isBlank()
        || EXCLUDED_PREFIXES.stream().anyMatch(uri::startsWith)) {
      return;
    }
    double millis = (System.nanoTime() - start) / 1_000_000.0;
    recorder.record(request.getMethod(), uri, millis, threw || response.getStatus() >= 500);
  }

  /** Counts an asynchronous request when it finishes, not when its first thread returns. */
  private final class Completion implements AsyncListener {

    private final HttpServletRequest request;
    private final HttpServletResponse response;
    private final long start;

    Completion(final HttpServletRequest request, final HttpServletResponse response,
        final long start) {
      this.request = request;
      this.response = response;
      this.start = start;
    }

    @Override
    public void onComplete(final AsyncEvent event) {
      record(request, response, start, false);
    }

    @Override
    public void onTimeout(final AsyncEvent event) {
      // onComplete follows a timeout, and that is where it is counted.
    }

    @Override
    public void onError(final AsyncEvent event) {
      // onComplete follows an error too.
    }

    @Override
    public void onStartAsync(final AsyncEvent event) {
      // A re-started async request keeps this listener only if it is added again; the
      // original start time still stands, so nothing to do.
    }
  }
}
