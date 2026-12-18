package com.aicm.account.application;

import com.aicm.account.domain.Account;
import java.sql.ResultSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChangeEmailTest {
    private final AccountService accounts = mock(AccountService.class);
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final AppsScriptSender sender = mock(AppsScriptSender.class);
    private final EmailRecoveryService mail;
    private String address = "User@aicm.test";

    ChangeEmailTest() throws Exception {
        when(sender.configured()).thenReturn(true);
        when(accounts.authenticate("user", "password")).thenReturn(new Account("id","user","","",1,null,null));
        ResultSet row = mock(ResultSet.class);
        when(row.getString(1)).thenReturn("id");
        when(row.getLong(2)).thenReturn(1L);
        when(row.getString(4)).thenAnswer(call -> address);
        when(db.query(anyString(), any(RowMapper.class), eq("user"))).thenAnswer(call -> {
            RowMapper<?> mapper = call.getArgument(1);
            return List.of(mapper.mapRow(row, 0));
        });
        mail = new EmailRecoveryService(accounts, db, mock(JavaMailSender.class), mock(BrevoSender.class),
                sender, Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8(), new AuthRateLimiter(), "", "", false);
    }

    @Test void sameAddressDoesNotSendOrStartCooldown() {
        for (String email : List.of("User@aicm.test", "USER@AICM.TEST")) {
            var error = assertThrows(AccountConflictException.class,
                    () -> mail.sendBinding("user", "password", email, "127.0.0.1"));
            assertTrue(error.getMessage().contains("新邮箱不能"));
        }
        verify(sender, never()).send(anyString(), any(), anyString());
        mail.sendBinding("user", "password", "user2@aicm.test", "127.0.0.1");
        verify(sender).send(eq("user2@aicm.test"), eq(EmailChallenges.Purpose.BIND), anyString());
    }

    @Test void sameAddressCannotBeConfirmedDirectly() {
        assertThrows(AccountConflictException.class, () -> mail.bind("user", "user@aicm.test", "123456"));
        verify(db, never()).update(anyString(), anyString(), anyString());
    }

    @Test void firstBindingWorks() {
        address = null;
        change();
    }

    @Test void differentAddressWithSameMaskWorks() {
        change();
    }

    private void change() {
        String next = "user2@aicm.test";
        mail.sendBinding("user", "password", "User2@aicm.test", "127.0.0.1");
        var code = ArgumentCaptor.forClass(String.class);
        verify(sender).send(eq(next), eq(EmailChallenges.Purpose.BIND), code.capture());
        when(db.update(anyString(), eq(next), eq("id"))).thenAnswer(call -> {
            address = next;
            return 1;
        });
        assertEquals("u***@aicm.test", mail.bind("user", next, code.getValue()).maskedEmail());
        assertEquals(next, address);
    }
}
