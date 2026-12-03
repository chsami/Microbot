package net.runelite.client.plugins.microbot.util.security;

/** Login screen states (client.getLoginIndex()) that answer a login attempt. */
public enum LoginIndex {
    CREDENTIALS(2, false),
    BAD_CREDENTIALS(3, true),
    AUTHENTICATOR(4, true),
    JAGEX_PLAY_NOW(10, false),
    BANNED(14, true),
    DISCONNECTED(24, true),
    TOO_MANY_ATTEMPTS(33, true),
    MEMBERS_WORLD(34, true),
    UNKNOWN(-1, false);

    private final int index;
    private final boolean answer;

    LoginIndex(int index, boolean answer) {
        this.index = index;
        this.answer = answer;
    }

    /** True when this screen is the game's answer to a submitted login. */
    public boolean isAnswer() {
        return answer;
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
