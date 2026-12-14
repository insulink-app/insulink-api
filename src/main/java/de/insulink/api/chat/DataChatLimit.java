package de.insulink.api.chat;

import de.insulink.api.claude.ClaudeDailyLimit;

/** Chat answers per user and day: a conversation takes several. */
public final class DataChatLimit extends ClaudeDailyLimit {
  public static final int MAXIMUM_PER_DAY = 30;

  public DataChatLimit() {
    super(MAXIMUM_PER_DAY);
  }
}
