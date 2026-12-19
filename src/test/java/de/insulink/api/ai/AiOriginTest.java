package de.insulink.api.ai;

import de.insulink.api.claude.ClaudeReply;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** The version has to move with the prompt, and the model has to be the one that answered. */
final class AiOriginTest {
  @Test
  void theVersionChangesWithTheFixedTexts() {
    var first = AiOrigin.ofPrompt("opus", "prompt", "schema");
    Assertions.assertEquals(first, AiOrigin.ofPrompt("opus", "prompt", "schema"));
    Assertions.assertNotEquals(first.promptVersion(),
      AiOrigin.ofPrompt("opus", "prompt!", "schema").promptVersion());
  }

  @Test
  void theModelIsTheOneOfTheLastAssistantMessage() {
    var reply = ClaudeReply.create("""
      {"type":"assistant","message":{"model":"claude-opus-x","content":[]}}
      {"type":"user","message":{"content":[]}}
      {"type":"assistant","message":{"model":"claude-sonnet-y","content":[]}}
      {"type":"result","is_error":false}
      """);
    var origin = AiOrigin.ofPrompt("opus", "prompt").answeredBy(reply.model());
    Assertions.assertEquals("claude-sonnet-y", origin.model());
    Assertions.assertEquals("opus",
      AiOrigin.ofPrompt("opus", "prompt").answeredBy(ClaudeReply.create("").model()).model());
  }
}
