package de.insulink.api.user.session;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.UUID;

/**
 * Which refresh tokens a session still redeems, apart from the controller.
 * The issue date of the newest redeemed token only widens what is accepted
 * once something was redeemed at all.
 */
final class UserSessionTest {
  private static final long HOUR_MILLIS = 3_600_000L;

  /** A session rotated just now, so only its latest burst is recent. */
  private UserSession openSession() {
    var session = UserSession.create(UUID.randomUUID(), UUID.randomUUID(),
      UserSessionStatus.ACTIVE, "", "", "", "", 0L, "current", 0L, null, null);
    session.updateRefreshToken("rotated");
    return session;
  }

  @Test
  void anUnknownTokenIsRefusedWhileNothingWasRedeemed() {
    var session = openSession();
    Assertions.assertFalse(session.acceptsRefreshToken("unknown",
      new Date(System.currentTimeMillis() - HOUR_MILLIS)));
  }

  @Test
  void aTokenIssuedSinceTheLastRedeemedOneIsAccepted() {
    var session = openSession();
    var redeemed = new Date(System.currentTimeMillis() - 2 * HOUR_MILLIS);
    session.markRedeemed(redeemed);
    Assertions.assertTrue(session.acceptsRefreshToken("unknown",
      new Date(redeemed.getTime() + HOUR_MILLIS)));
  }

  @Test
  void redeemingAnOlderTokenNeverMovesTheMarkBack() {
    var session = openSession();
    var newer = new Date(System.currentTimeMillis() - HOUR_MILLIS);
    session.markRedeemed(newer);
    session.markRedeemed(new Date(newer.getTime() - HOUR_MILLIS));
    Assertions.assertFalse(session.acceptsRefreshToken("unknown",
      new Date(newer.getTime() - 1000L)));
  }
}
