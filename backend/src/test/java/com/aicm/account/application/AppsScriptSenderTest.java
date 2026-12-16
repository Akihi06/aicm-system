package com.aicm.account.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;

import static org.junit.jupiter.api.Assertions.*;

class AppsScriptSenderTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final String deployment = "AKfy" + "z".repeat(50);
    private final String key = "sample-only-".repeat(4);

    @Test void requiresBothSettingsAndIsolatesDemoMail() {
        var relay = new AppsScriptSender(mapper, deployment, key);
        var missing = new AppsScriptSender(mapper, deployment, "");
        assertTrue(relay.configured());
        assertFalse(missing.configured());
        assertFalse(new AppsScriptSender(mapper, deployment + "/redirect", key).configured());
        assertFalse(new AppsScriptSender(mapper, deployment, "short").configured());
        assertThrows(MailSendException.class, () -> missing.send("qa@example.test", EmailChallenges.Purpose.BIND, "012345"));
        assertTrue(service(relay, false).enabled());
        assertFalse(service(relay, true).enabled());
        assertFalse(service(missing, false).enabled());
    }

    private EmailRecoveryService service(AppsScriptSender sender, boolean demo) {
        return new EmailRecoveryService(null, null, null, new BrevoSender("", mapper),
                sender, null, null, "", "", demo);
    }

    @Test void signsExactPayloadAndPreservesLeadingZero() throws Exception {
        var sender = new AppsScriptSender(mapper, deployment, key);
        var req = sender.request("qa@example.test", EmailChallenges.Purpose.RESET, "012345");
        assertEquals("https://script.google.com/macros/s/" + deployment + "/exec", req.uri().toString());
        assertEquals("POST", req.method());
        var subscriber = HttpResponse.BodySubscribers.ofString(StandardCharsets.UTF_8);
        req.bodyPublisher().orElseThrow().subscribe(new java.util.concurrent.Flow.Subscriber<java.nio.ByteBuffer>() {
                    public void onSubscribe(java.util.concurrent.Flow.Subscription s) { subscriber.onSubscribe(s); }
                    public void onNext(java.nio.ByteBuffer item) { subscriber.onNext(List.of(item)); }
                    public void onError(Throwable err) { subscriber.onError(err); }
                    public void onComplete() { subscriber.onComplete(); }
                });
        String json = subscriber.getBody().toCompletableFuture().get(2, TimeUnit.SECONDS);
        assertFalse(json.contains(key));
        var envelope = mapper.readTree(json);
        String payload = envelope.get("payload").asText();
        var challenge = mapper.readTree(payload);
        assertEquals("012345", challenge.get("code").asText());
        assertEquals("RESET", challenge.get("purpose").asText());
        assertEquals("qa@example.test", challenge.get("to").asText());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        assertEquals(Base64.getEncoder().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))),
                envelope.get("signature").asText());
    }

    @Test void onlyFollowsContentServiceRedirectAsAnEmptyGet() throws Exception {
        var read = AppsScriptSender.readResult(URI.create("https://script.googleusercontent.com/macros/echo?test=yes"));
        assertEquals("GET", read.method());
        assertTrue(read.bodyPublisher().isEmpty());
        for (String url : List.of("https://accounts.google.com/login", "http://script.googleusercontent.com/macros/echo",
                "https://script.googleusercontent.com@other.example/macros/echo")) {
            assertThrows(IOException.class, () -> AppsScriptSender.readResult(URI.create(url)));
        }
    }
}
