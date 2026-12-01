package net.runelite.client.plugins.microbot.util.security;

/** Login screen states (client.getLoginIndex()) that answer a login attempt. */
public enum LoginIndex {
    CREDENTIALS(2, null),
    BAD_CREDENTIALS(3, LoginOutcome.BAD_CREDENTIALS),
    AUTHENTICATOR(4, LoginOutcome.AUTHENTICATOR_REQUIRED),
    JAGEX_PLAY_NOW(10, null),
    BANNED(14, LoginOutcome.BANNED),
    DISCONNECTED(24, LoginOutcome.DISCONNECTED),
    TOO_MANY_ATTEMPTS(33, LoginOutcome.LOCKED_OUT),
    MEMBERS_WORLD(34, LoginOutcome.MEMBERS_WORLD),
    UNKNOWN(-1, null);

    private final int index;
    private final LoginOutcome outcome;

    LoginIndex(int index, LoginOutcome outcome) {
        this.index = index;
        this.outcome = outcome;
    }

    /** True when this screen is the game's answer to a submitted login. */
    public boolean isAnswer() {
        return outcome != null;
    }

    /** The answer this screen gives, or null when it is not one. */
    public LoginOutcome outcome() {
        return outcome;
    }

    public static LoginIndex of(int index) {
        for (LoginIndex value : values()) {
            if (value.index == index) {
                return value;
            }
        }
        return UNKNOWN;
    }
}
