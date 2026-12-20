package com.campuscore.auth;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.notification.MailGateway;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** SEC-01 password reset, SEC-02 lockout after repeated failed sign-ins. */
@Service
public class AccountSecurity {
    static final Duration LOCK_FOR = Duration.ofMinutes(15);
    static final Duration RESET_VALID_FOR = Duration.ofHours(1);

    private final JdbcClient jdbc;
    private final SettingsService settings;
    private final PasswordEncoder passwordEncoder;
    private final MailGateway mail;
    private final Clock clock;
    private final String appUrl;
    private final SecureRandom random = new SecureRandom();

    public AccountSecurity(JdbcClient jdbc, SettingsService settings, PasswordEncoder passwordEncoder, MailGateway mail,
                           Clock clock, @Value("${campuscore.app-url:http://localhost:5173}") String appUrl) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.passwordEncoder = passwordEncoder;
        this.mail = mail;
        this.clock = clock;
        this.appUrl = appUrl;
    }

    /** Throws LockedException while the account is locked. */
    public void checkNotLocked(long userId) {
        Optional<Timestamp> until = jdbc.sql("SELECT locked_until FROM app_user WHERE id = ? AND locked_until > ?")
                .params(userId, Timestamp.from(clock.instant())).query(Timestamp.class).optional();
        if (until.isPresent()) {
            long minutes = Math.max(1, Duration.between(clock.instant(), until.get().toInstant()).toMinutes() + 1);
            throw new LockedException("Too many failed sign-ins. Try again in " + minutes
                    + " minute(s), or reset your password.");
        }
    }

    /** Separate transaction, so the count survives the failed login's rollback. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(long userId) {
        int max = settings.getInt(SettingKey.LOGIN_MAX_ATTEMPTS);
        jdbc.sql("""
                UPDATE app_user SET failed_logins = failed_logins + 1,
                       locked_until = CASE WHEN failed_logins + 1 >= ? THEN CAST(? AS TIMESTAMPTZ) ELSE locked_until END
                WHERE id = ?""").params(max, Timestamp.from(clock.instant().plus(LOCK_FOR)), userId).update();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSuccess(long userId) {
        jdbc.sql("UPDATE app_user SET failed_logins = 0, locked_until = NULL WHERE id = ? AND (failed_logins > 0 OR locked_until IS NOT NULL)")
                .param(userId).update();
    }

    /**
     * SEC-01: emails a single-use link valid for an hour. The answer is the same whether or not the
     * address has an account, so the form cannot be used to find out who is registered.
     */
    @Transactional
    public void requestReset(String email) {
        record U(long id, String email, String fullName) {}
        Optional<U> user = jdbc.sql("SELECT id, email, full_name FROM app_user WHERE lower(email) = lower(?)")
                .param(email.trim()).query(U.class).optional();
        if (user.isEmpty()) return;
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        jdbc.sql("DELETE FROM password_reset_token WHERE user_id = ? AND used_at IS NULL").param(user.get().id()).update();
        jdbc.sql("INSERT INTO password_reset_token (token_hash, user_id, expires_at) VALUES (?, ?, ?)")
                .params(sha256(token), user.get().id(), Timestamp.from(clock.instant().plus(RESET_VALID_FOR))).update();
        mail.send(user.get().email(), "[CampusCore] Reset your password",
                "Hello " + user.get().fullName() + ",\n\nUse this link within an hour to choose a new password:\n"
                        + appUrl + "/reset-password?token=" + token
                        + "\n\nIf you did not ask for this, you can ignore this email.");
    }

    @Transactional
    public void reset(String token, String newPassword) {
        if (newPassword == null || newPassword.length() < 8) throw new BusinessRuleException("SEC-01", "Use at least 8 characters");
        Instant now = clock.instant();
        Long userId = jdbc.sql("""
                UPDATE password_reset_token SET used_at = ? WHERE token_hash = ? AND used_at IS NULL AND expires_at > ?
                RETURNING user_id""").params(Timestamp.from(now), sha256(token == null ? "" : token), Timestamp.from(now))
                .query(Long.class).optional()
                .orElseThrow(() -> new BusinessRuleException("SEC-01", "This reset link is invalid or has expired. Ask for a new one."));
        jdbc.sql("UPDATE app_user SET password_hash = ?, failed_logins = 0, locked_until = NULL WHERE id = ?")
                .params(passwordEncoder.encode(newPassword), userId).update();
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
