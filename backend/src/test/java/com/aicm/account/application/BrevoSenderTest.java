package com.aicm.account.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import static org.junit.jupiter.api.Assertions.*;

class BrevoSenderTest {
    @Test void preparesOnlyOneRecipientAndNoCredentials() throws Exception {
        var mapper = new ObjectMapper();
        assertFalse(new BrevoSender(" ", mapper).configured());
        var client = new BrevoSender("fake-api-token", mapper);
        var message = new SimpleMailMessage();
        message.setFrom("sender@example.test");
        message.setTo("user@example.test");
        message.setSubject("邮箱绑定");
        message.setText("测试验证码");
        var json = mapper.readTree(client.payload(message));
        assertEquals("sender@example.test", json.at("/sender/email").asText());
        assertEquals("user@example.test", json.at("/to/0/email").asText());
        assertEquals("测试验证码", json.path("textContent").asText());
        assertEquals(1, json.path("to").size());
        assertFalse(json.toString().contains("fake-api-token"));
    }
}
