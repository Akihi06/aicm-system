package com.aicm.notification;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ReminderDigestTest {
    private final Instant now=Instant.parse("2026-12-31T15:00:00Z");
    @Test void explicitDetailsLimitTitlesAndRenderBeijingTime() {
        var row=new ReminderDigest.Entry("提交报告\nexample.test",now.plusSeconds(7500));
        var text=ReminderDigest.build(Collections.nCopies(10,row),now).text("https://team.example.org/");
        assertThat(text).endsWith("https://team.example.org/notifications");
        assertThat(text).contains("提交报告 example。test","2027-01-01 01:05","剩余 2 小时 5 分钟","另有 2 项")
                .doesNotContain("example.test");
        assertThat(ReminderDigest.build(List.of(new ReminderDigest.Entry("测试",now.minusSeconds(30))),now)
                .text("")).contains("已逾期不足 1 分钟").doesNotContain("https://");
        assertThat(ReminderDigest.build(List.of(row),now).text("https://site.test/redirect?url=other"))
                .doesNotContain("https://");
    }

    @Test void genericTemplateHasNoDetails() {
        var digest=ReminderDigest.build(List.of(new ReminderDigest.Entry(null,now)),now);
        assertThat(digest.items()).isEmpty();
        assertThat(digest.text("https://team.example.org")).contains("消息中心").doesNotContain("2026","剩余","https://");
    }
}
