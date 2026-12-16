// The one stdin line the CLI gets (docs/CLAUDE_RUNNER.md). stream-json stdin
// also takes control requests (set the permission mode, add an MCP server,
// which starts any command), so the caller's message is never passed through:
// it is rebuilt from text blocks and base64 images alone, and anything else
// refuses the run.
const IMAGE_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp', 'image/gif']);
// Ten photos, the food database and the question.
const MAXIMUM_BLOCKS = 12;

function isText(block) {
  return block.type === 'text' && typeof block.text === 'string';
}

function isImage(block) {
  const source = block.source;
  return block.type === 'image' && typeof source === 'object' && source !== null
    && source.type === 'base64' && IMAGE_TYPES.has(source.media_type)
    && typeof source.data === 'string';
}

/** A fresh copy of a text or base64 image block, or null for any other block. */
function contentBlock(block) {
  if (typeof block !== 'object' || block === null) {
    return null;
  }
  if (isText(block)) {
    return { type: 'text', text: block.text };
  }
  if (isImage(block)) {
    const { media_type: mediaType, data } = block.source;
    return { type: 'image', source: { type: 'base64', media_type: mediaType, data } };
  }
  return null;
}

/**
 * The user message to write to the CLI's stdin, rebuilt from the request's
 * {type: "user", message: {role: "user", content: [...]}}, or null when it is
 * anything else.
 */
export function userMessage(message) {
  const inner = typeof message === 'object' && message !== null ? message.message : null;
  const valid = message?.type === 'user' && typeof inner === 'object' && inner !== null
    && inner.role === 'user' && Array.isArray(inner.content)
    && inner.content.length > 0 && inner.content.length <= MAXIMUM_BLOCKS;
  if (!valid) {
    return null;
  }
  const content = inner.content.map(contentBlock);
  if (content.includes(null)) {
    return null;
  }
  return { type: 'user', message: { role: 'user', content } };
}
