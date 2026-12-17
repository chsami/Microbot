package net.runelite.client.plugins.microbot.util.security;

/** Where a login stands: what the game answered, or how far it got. */
public enum LoginOutcome {
    SESSION_EXPIRED, BAD_CREDENTIALS, AUTHENTICATOR_REQUIRED, BANNED,
    MEMBERS_WORLD, DISCONNECTED, LOCKED_OUT,
    READY, LOGGING_IN, WELCOME_SCREEN, BUSY, PAUSED,
    WORLD_NOT_ALLOWED, WRONG_WORLD, TIMED_OUT, NO_PROFILE, ERROR;

    /** Retrying cannot fix these; the account owner has to act. */
    public boolean needsPerson() {
        return this == SESSION_EXPIRED || this == BAD_CREDENTIALS
                || this == AUTHENTICATOR_REQUIRED || this == BANNED;
    }

    /** True when trying the login again can help. */
    public boolean retryable() {
        return !needsPerson() && this != WORLD_NOT_ALLOWED && this != NO_PROFILE && this != READY;
    }
}
