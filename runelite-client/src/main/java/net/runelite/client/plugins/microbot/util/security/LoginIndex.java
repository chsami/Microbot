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

    /** The text for the login error this screen shows, or null when it is not an error. */
    public static String describe(int loginIndex) {
        switch (loginIndex) {
            case 3:
                return "Wrong username or password";
            case 4:
                return "Authenticator code needed";
            case 14:
                return "Account is banned";
            case 24:
                return "Disconnected from server";
            case 34:
                return "Non-member account cannot login to members world";
            case LoginLockout.LOGIN_INDEX_TOO_MANY_ATTEMPTS:
                return "Too many login attempts - wait before retrying";
            default:
                return null;
        }
    }
}
