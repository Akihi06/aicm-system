package com.aicm.account.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.stereotype.Component;

@Component
public class BrevoSender {
    private static final URI ENDPOINT = URI.create("https://api.brevo.com/v3/smtp/email");
    private final String key;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    public BrevoSender(@Value("${BREVO_API_KEY:}") String key, ObjectMapper mapper) {
        this.key = key.trim();
        this.mapper = mapper;
    }

    boolean configured() { return !key.isBlank(); }

    byte[] payload(SimpleMailMessage message) throws IOException {
        return mapper.writeValueAsBytes(Map.of(
                "sender", Map.of("email", message.getFrom(), "name", "AICM"),
                "to", List.of(Map.of("email", message.getTo()[0])),
                "subject", message.getSubject(), "textContent", message.getText()));
    }

    void send(SimpleMailMessage message) {
        try {
            var request = HttpRequest.newBuilder(ENDPOINT).timeout(Duration.ofSeconds(10))
                    .header("api-key", key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload(message))).build();
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status == 201) return;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalArgumentException ignored) {
            // Never log addresses, codes, API headers or provider response bodies.
        }
        throw new MailSendException("Email delivery was not accepted");
    }
}
