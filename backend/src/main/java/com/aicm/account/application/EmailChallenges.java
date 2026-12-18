package com.aicm.account.application;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;

// Single application instance. Restarting it cancels all outstanding challenges.
final class EmailChallenges {
    enum Purpose { BIND, RESET, REMINDER }
    record Owner(String id, long version, long emailRevision) {}
    private record Key(String id, Purpose purpose) {}
    private record Ticket(Owner owner, String email, String hash, Instant issued, int attempts) {}

    private final Map<Key, Ticket> tickets = new HashMap<>();
    private final Map<String, Instant> sent = new HashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final PasswordEncoder encoder;
    private final Clock clock;

    EmailChallenges(PasswordEncoder encoder, Clock clock) {
        this.encoder = encoder;
        this.clock = clock;
    }

    synchronized String issue(Owner owner, Purpose purpose, String email) {
        Instant now = clock.instant();
        tickets.values().removeIf(t -> !t.issued().plusSeconds(300).isAfter(now));
        sent.values().removeIf(t -> !t.plusSeconds(60).isAfter(now));
        Key key = new Key(owner.id(), purpose);
        String recipient = purpose + ":" + email.toLowerCase(Locale.ROOT);
        Ticket existing = tickets.get(key);
        if (sent.containsKey(recipient) || (existing != null && existing.issued().plusSeconds(60).isAfter(now))) {
            throw new AuthenticationRateLimitException("发送过于频繁，请稍后再试");
        }
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        tickets.put(key, new Ticket(owner, email, encoder.encode(code), now, 5));
        sent.put(recipient, now);
        return code;
    }

    synchronized void consume(Owner owner, Purpose purpose, String email, String code) {
        Key key = new Key(owner.id(), purpose);
        Ticket t = tickets.get(key);
        if (t == null || !t.owner().equals(owner) || t.attempts() <= 0 ||
                !t.issued().plusSeconds(300).isAfter(clock.instant())) throw invalid();
        if (!t.email().equals(email) || !encoder.matches(code, t.hash())) {
            tickets.put(key, new Ticket(t.owner(), t.email(), t.hash(), t.issued(), t.attempts()-1));
            throw invalid();
        }
        tickets.remove(key);
    }

    static CredentialVerificationException invalid() {
        return new CredentialVerificationException("验证码无效或已过期，请检查账号并使用最新验证码");
    }
}
