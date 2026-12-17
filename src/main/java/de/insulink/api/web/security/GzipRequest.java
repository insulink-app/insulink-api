package de.insulink.api.web.security;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.springframework.http.HttpHeaders;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.zip.GZIPInputStream;

/**
 * A request whose gzip body is unpacked while it is read. The headers that
 * describe the packed body are hidden: Spring would otherwise stop reading at
 * the packed length and cut the JSON off.
 */
public final class GzipRequest extends HttpServletRequestWrapper {
  private ServletInputStream body;

  public GzipRequest(HttpServletRequest request) {
    super(request);
  }

  @Override
  public ServletInputStream getInputStream() throws IOException {
    if (body == null) {
      body = new UnpackedBody(new GZIPInputStream(super.getInputStream()));
    }
    return body;
  }

  @Override
  public BufferedReader getReader() throws IOException {
    return new BufferedReader(
      new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
  }

  @Override
  public int getContentLength() {
    return -1;
  }

  @Override
  public long getContentLengthLong() {
    return -1;
  }

  @Override
  public String getHeader(String name) {
    return describesPackedBody(name) ? null : super.getHeader(name);
  }

  @Override
  public Enumeration<String> getHeaders(String name) {
    return describesPackedBody(name) ? Collections.emptyEnumeration()
      : super.getHeaders(name);
  }

  @Override
  public Enumeration<String> getHeaderNames() {
    return Collections.enumeration(Collections.list(super.getHeaderNames())
      .stream().filter(name -> !describesPackedBody(name)).toList());
  }

  private boolean describesPackedBody(String name) {
    return HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name)
      || HttpHeaders.CONTENT_ENCODING.equalsIgnoreCase(name);
  }

  /**
   * The unpacked bytes, refused past {@link #MAXIMUM_BYTES}: a few packed
   * kilobytes can unpack to gigabytes and would take the server's memory.
   */
  private static final class UnpackedBody extends ServletInputStream {
    /** What the proxy lets through for a plain body (client_max_body_size). */
    private static final long MAXIMUM_BYTES = 16 * 1024 * 1024;

    private final InputStream unpacked;
    private long count;
    private boolean finished;

    private UnpackedBody(InputStream unpacked) {
      this.unpacked = unpacked;
    }

    @Override
    public int read() throws IOException {
      var single = new byte[1];
      return read(single, 0, 1) < 0 ? -1 : single[0] & 0xFF;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
      var read = unpacked.read(buffer, offset, length);
      finished = read < 0;
      count += Math.max(0, read);
      if (count > MAXIMUM_BYTES) {
        throw new IOException("unpacked request body is too large");
      }
      return read;
    }

    @Override
    public void close() throws IOException {
      unpacked.close();
    }

    @Override
    public boolean isFinished() {
      return finished;
    }

    @Override
    public boolean isReady() {
      return true;
    }

    @Override
    public void setReadListener(ReadListener listener) {
      throw new UnsupportedOperationException("read with getInputStream");
    }
  }
}
