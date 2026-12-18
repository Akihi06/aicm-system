package com.aicm.account.application;

import com.aicm.notification.ReminderDigest;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailSendException;
import org.springframework.stereotype.Component;

@Component
public final class AppsScriptSender {
    private final ObjectMapper mapper;
    private final String deployment;
    private final String secret;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NEVER).build();

    public AppsScriptSender(ObjectMapper mapper, @Value("${AICM_SCRIPT_ID:}") String deployment,
                            @Value("${AICM_MAIL_SECRET:}") String secret) {
        this.mapper = mapper;
        this.deployment = deployment.strip();
        this.secret = secret.strip();
    }

    boolean configured() {
        return deployment.matches("[A-Za-z0-9_-]{30,256}") && secret.length() >= 32;
    }

    private record Challenge(long time, String nonce, String to, String purpose, String code,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) ReminderDigest digest) {}
    private record Signed(String payload, String signature) {}

    HttpRequest request(String to, EmailChallenges.Purpose purpose, String code)
            throws IOException, GeneralSecurityException {
        return request(to,purpose,code,null);
    }

    HttpRequest request(String to, EmailChallenges.Purpose purpose, String code, ReminderDigest digest)
            throws IOException, GeneralSecurityException {
        if (!configured()) throw new MailSendException("Missing mail configuration");
        var challenge = new Challenge(Instant.now().getEpochSecond(), UUID.randomUUID().toString(),
                to, purpose.name(), code, purpose==EmailChallenges.Purpose.REMINDER?digest:null);
        String payload = mapper.writeValueAsString(challenge);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = Base64.getEncoder().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        return HttpRequest.newBuilder(URI.create("https://script.google.com/macros/s/" + deployment + "/exec"))
                .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(new Signed(payload, signature))))
                .build();
    }

    // ContentService returns a one-time URL. Never forward the signed POST to a redirect.
    static HttpRequest readResult(URI url) throws IOException {
        if (!"https".equals(url.getScheme()) || !"script.googleusercontent.com".equals(url.getRawAuthority())
                || !"/macros/echo".equals(url.getRawPath())) throw new IOException("Unexpected mail redirect");
        return HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(8)).GET().build();
    }

    void send(String to, EmailChallenges.Purpose purpose, String code) {
        send(to,purpose,code,null);
    }

    void send(String to, EmailChallenges.Purpose purpose, String code, ReminderDigest digest) {
        try {
            var handler = HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8);
            var result = client.send(request(to, purpose, code,digest), handler);
            if (result.statusCode() == 302 || result.statusCode() == 303) {
                URI location = URI.create(result.headers().firstValue("Location").orElse(""));
                result = client.send(readResult(location), handler);
            }
            if (result.statusCode() == 200 && "AICM_SENT".equals(result.body().strip())) return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | GeneralSecurityException | IllegalArgumentException ignored) {
            // Do not log addresses, codes, payloads or temporary Google links.
        }
        throw new MailSendException("Gmail delivery was not confirmed");
    }
}
