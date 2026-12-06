package net.runelite.client.plugins.microbot.util.security;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;

/** Accounts whose last login failed in a way only a person can fix; automatic logins for them stop. */
@Slf4j
public final class LoginLatch {
    private static final Map<String, LoginOutcome> LATCHED = new ConcurrentHashMap<>();

    private LoginLatch() {
    }

    public static void set(String account, LoginOutcome why) {
        if (account != null && why != null && LATCHED.put(key(account), why) != why) {
            log.warn("Automatic logins stopped for this profile: {}", why.name().toLowerCase(Locale.ROOT).replace('_', ' '));
        }
    }

    public static Optional<LoginOutcome> get(String account) {
        return account == null ? Optional.empty() : Optional.ofNullable(LATCHED.get(key(account)));
    }

    public static void clear(String account) {
        if (account != null) {
            LATCHED.remove(key(account));
        }
    }

    static void clearAll() {
        LATCHED.clear();
    }

    private static String key(String account) {
        return account.toLowerCase(Locale.ROOT);
    }
}
