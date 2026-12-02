package net.runelite.client.plugins.microbot.util.security;

/** One readable snapshot of a login: where it stands, with the login screen index and world when known. */
public final class LoginStatus {
    private final LoginOutcome outcome;
    private final String message;
    private final int loginIndex;
    private final int world;
    private final long elapsedMs;

    LoginStatus(LoginOutcome outcome, String message, int loginIndex, int world, long elapsedMs) {
        this.outcome = outcome;
        this.message = message;
        this.loginIndex = loginIndex;
        this.world = world;
        this.elapsedMs = elapsedMs;
    }

    public LoginOutcome getOutcome() {
        return outcome;
    }

    public String getMessage() {
        return message;
    }

    /** The login screen index, -1 when unknown. */
    public int getLoginIndex() {
        return loginIndex;
    }

    public boolean hasLoginIndex() {
        return loginIndex >= 0;
    }

    /** The world the client is on, -1 when unknown. */
    public int getWorld() {
        return world;
    }

    public long getElapsedMs() {
        return elapsedMs;
    }

    public boolean isReady() {
        return outcome == LoginOutcome.READY;
    }

    public LoginStatus withElapsed(long elapsedMs) {
        return new LoginStatus(outcome, message, loginIndex, world, elapsedMs);
    }

    public LoginStatus withWorld(int world) {
        return new LoginStatus(outcome, message, loginIndex, world, elapsedMs);
    }
}
