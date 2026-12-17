package de.insulink.api.web.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A controller must not notice whether its body came packed. */
final class GzipRequestFilterTest {
  private final MockMvc mockMvc = MockMvcBuilders
    .standaloneSetup(new LengthController())
    .addFilters(new GzipRequestFilter()).build();

  @RestController
  static final class LengthController {
    @PostMapping("/length/")
    String length(@RequestBody String payload) {
      return String.valueOf(payload.length());
    }
  }

  private static byte[] gzip(String text) throws IOException {
    var packed = new ByteArrayOutputStream();
    try (var stream = new GZIPOutputStream(packed)) {
      stream.write(text.getBytes(StandardCharsets.UTF_8));
    }
    return packed.toByteArray();
  }

  /** Far longer unpacked than packed, so a kept content length would cut it. */
  @Test
  void aPackedBodyIsReadWhole() throws Exception {
    var packed = gzip("a".repeat(100_000));
    mockMvc.perform(post("/length/").contentType(MediaType.APPLICATION_JSON)
        .header("Content-Encoding", "gzip")
        .header("Content-Length", packed.length).content(packed))
      .andExpect(status().isOk()).andExpect(content().string("100000"));
  }

  @Test
  void aPlainBodyStaysAndTheReplyOffersGzip() throws Exception {
    mockMvc.perform(post("/length/").contentType(MediaType.APPLICATION_JSON)
        .content("plain"))
      .andExpect(content().string("5"))
      .andExpect(header().string("Accept-Encoding", "gzip"));
  }

  @Test
  void aBodyThatUnpacksTooLargeIsRefused() throws Exception {
    mockMvc.perform(post("/length/").contentType(MediaType.APPLICATION_JSON)
        .header("Content-Encoding", "gzip")
        .content(gzip("a".repeat(17 * 1024 * 1024))))
      .andExpect(status().isBadRequest());
  }
}
