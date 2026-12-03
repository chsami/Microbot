package net.runelite.client.plugins.microbot.util.security;

/** What the game answered to a login attempt. */
public enum LoginOutcome {
    SESSION_EXPIRED, BAD_CREDENTIALS, AUTHENTICATOR_REQUIRED, BANNED,
    MEMBERS_WORLD, DISCONNECTED, LOCKED_OUT;

    /** Retrying cannot fix these; the account owner has to act. */
    public boolean needsPerson() {
        return this == SESSION_EXPIRED || this == BAD_CREDENTIALS
                || this == AUTHENTICATOR_REQUIRED || this == BANNED;
    }
}
