package com.simonrowe.clienterror;

/**
 * What a browser sends when a page crashes. Every field is optional and untrusted: anyone can
 * post this, so the controller truncates and flattens each one before it reaches a log line.
 *
 * @param message the error's message
 * @param stack the error's stack trace
 * @param componentStack React's component stack, when the crash happened while rendering
 * @param path the page's path, without its query or fragment
 * @param userAgent the browser's user agent
 */
public record ClientErrorReport(
    String message,
    String stack,
    String componentStack,
    String path,
    String userAgent
) {
}
