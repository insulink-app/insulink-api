package de.insulink.api.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Reads request bodies sent with {@code Content-Encoding: gzip} as if they had
 * come plain. The meal photos are why: base64 in JSON is a third larger than
 * the JPEGs, and gzip takes nearly all of that back off the upload.
 *
 * Every reply names gzip in {@code Accept-Encoding} (RFC 9110, 12.5.3), so the
 * app only compresses for a server that can read it.
 */
@Component
public final class GzipRequestFilter extends OncePerRequestFilter {
  private static final String GZIP = "gzip";

  @Override
  protected void doFilterInternal(
    HttpServletRequest request, HttpServletResponse response,
    FilterChain filterChain
  ) throws ServletException, IOException {
    response.setHeader(HttpHeaders.ACCEPT_ENCODING, GZIP);
    if (GZIP.equalsIgnoreCase(request.getHeader(HttpHeaders.CONTENT_ENCODING))) {
      filterChain.doFilter(new GzipRequest(request), response);
      return;
    }
    filterChain.doFilter(request, response);
  }
}
