package com.relic.notification;

import com.relic.identity.IdentityEmailDirectory;
import com.relic.notification.application.NotificationEmailDispatch;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class NotificationEmailDispatchTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final JavaMailSender mail = mock(JavaMailSender.class);
    private final IdentityEmailDirectory directory = mock(IdentityEmailDirectory.class);

    @Test
    void disabledWorkerDoesNothing() {
        var dispatch = new NotificationEmailDispatch(jdbc, mail, directory, false, "no-reply@relic.local");
        dispatch.dispatch();

        verifyNoInteractions(jdbc, mail, directory);
    }

    @Test
    void sendsEmailWhenEnabledAndUpdatesStatusToSent() {
        var intentId = UUID.randomUUID();
        var userId = UUID.randomUUID();
        var orderId = UUID.randomUUID();

        // Stub query to return one PENDING intent
        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            var rs = mock(java.sql.ResultSet.class);
            when(rs.getObject("id", UUID.class)).thenReturn(intentId);
            when(rs.getObject("recipient_user_id", UUID.class)).thenReturn(userId);
            when(rs.getObject("order_id", UUID.class)).thenReturn(orderId);
            when(rs.getString("notification_type")).thenReturn("ORDER_PLACED");
            when(rs.getInt("attempts")).thenReturn(0);
            return List.of(mapper.mapRow(rs, 1));
        }).when(jdbc).query(anyString(), any(RowMapper.class));

        when(directory.activeEmail(userId)).thenReturn(Optional.of("buyer@example.com"));

        var dispatch = new NotificationEmailDispatch(jdbc, mail, directory, true, "no-reply@relic.local");
        dispatch.dispatch();

        verify(mail).send(any(SimpleMailMessage.class));
        verify(jdbc).update(contains("SENT"), eq(intentId));
    }

    @Test
    void retriesWithBackoffWhenSmtpThrows() {
        var intentId = UUID.randomUUID();
        var userId = UUID.randomUUID();
        var orderId = UUID.randomUUID();

        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            var rs = mock(java.sql.ResultSet.class);
            when(rs.getObject("id", UUID.class)).thenReturn(intentId);
            when(rs.getObject("recipient_user_id", UUID.class)).thenReturn(userId);
            when(rs.getObject("order_id", UUID.class)).thenReturn(orderId);
            when(rs.getString("notification_type")).thenReturn("ORDER_PLACED");
            when(rs.getInt("attempts")).thenReturn(0);
            return List.of(mapper.mapRow(rs, 1));
        }).when(jdbc).query(anyString(), any(RowMapper.class));

        when(directory.activeEmail(userId)).thenReturn(Optional.of("buyer@example.com"));
        doThrow(new org.springframework.mail.MailSendException("SMTP timeout")).when(mail).send(any(SimpleMailMessage.class));

        var dispatch = new NotificationEmailDispatch(jdbc, mail, directory, true, "no-reply@relic.local");
        dispatch.dispatch();

        // Should update next_attempt_at with attempts = 1
        verify(jdbc).update(contains("next_attempt_at"), eq(1), any(), eq(intentId));
    }

    @Test
    void marksFailedAfterMaxAttempts() {
        var intentId = UUID.randomUUID();
        var userId = UUID.randomUUID();
        var orderId = UUID.randomUUID();

        doAnswer(invocation -> {
            RowMapper<?> mapper = invocation.getArgument(1);
            var rs = mock(java.sql.ResultSet.class);
            when(rs.getObject("id", UUID.class)).thenReturn(intentId);
            when(rs.getObject("recipient_user_id", UUID.class)).thenReturn(userId);
            when(rs.getObject("order_id", UUID.class)).thenReturn(orderId);
            when(rs.getString("notification_type")).thenReturn("ORDER_PLACED");
            when(rs.getInt("attempts")).thenReturn(4); // 4 + 1 = 5 >= 5 -> FAILED
            return List.of(mapper.mapRow(rs, 1));
        }).when(jdbc).query(anyString(), any(RowMapper.class));

        when(directory.activeEmail(userId)).thenReturn(Optional.of("buyer@example.com"));
        doThrow(new org.springframework.mail.MailSendException("SMTP error")).when(mail).send(any(SimpleMailMessage.class));

        var dispatch = new NotificationEmailDispatch(jdbc, mail, directory, true, "no-reply@relic.local");
        dispatch.dispatch();

        verify(jdbc).update(contains("FAILED"), eq(5), eq(intentId));
    }
}

