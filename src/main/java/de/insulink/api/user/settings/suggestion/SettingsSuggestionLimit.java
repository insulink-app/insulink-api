package de.insulink.api.user.settings.suggestion;

import de.insulink.api.claude.ClaudeDailyLimit;

/** Settings reviews per user and day: the user's data hardly changes within one. */
public final class SettingsSuggestionLimit extends ClaudeDailyLimit {
  public static final int MAXIMUM_PER_DAY = 5;

  public SettingsSuggestionLimit() {
    super(MAXIMUM_PER_DAY);
  }
}
