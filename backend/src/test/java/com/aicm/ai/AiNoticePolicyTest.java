package com.aicm.ai;

import com.aicm.ai.AiModels.DraftCandidate;
import com.aicm.ai.AiModels.UpdateCandidate;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class AiNoticePolicyTest {
    private final LocalDate date = LocalDate.of(2026,12,14);
    private final Map<String,String> task = Map.of("title","写报告","requirement","提交 PDF","dueAt","2026-12-17T12:00:00Z");
    private final DraftCandidate draft = new DraftCandidate("写报告","2026-12-20T12:59:59Z","提交 PDF",
            List.of("林夏"), List.of(), Map.of("dueAt","2026-12-20T20:59:59+08:00"));

    @Test void keepsNamingClarificationWithOneDeliveryOnly() {
        var main=new DraftCandidate("提交实验报告","2026-12-22T10:00:00Z","格式 PDF",List.of("各组"),List.of(),Map.of());
        var note=new DraftCandidate("文件命名要求：需包含组号","2026-12-21T16:00:00Z","文件名需写组号",
                List.of("老师"),List.of(),Map.of("title","文件名需要写组号吗？"));
        var items=AiNoticePolicy.attachNamingNote(List.of(note,main));
        assertThat(items).hasSize(1);
        assertThat(items.get(0).requirement()).contains("PDF","组号");
        assertThat(items.get(0).dueAt()).isEqualTo(main.dueAt());
        assertThat(items.get(0).personHints()).containsExactly("各组");
        var second=new DraftCandidate("文件命名规则独立提交",null,"",List.of(),List.of(),Map.of("title","提交文件命名规则"));
        assertThat(AiNoticePolicy.attachNamingNote(List.of(main,second))).containsExactly(main,second);
        assertThat(AiNoticePolicy.attachNamingNote(List.of(main,note,second))).hasSize(3);
    }

    @Test void senderIsNotAnExecutorWhenTheNoticeAssignsGroupLeaders() {
        for (var proof : List.of(Map.of("title","请各组组长在周五前提交报告","personHints","陈老师"),
                                Map.of("title","提交报告","personHints","请各组组长"))) {
            var image = new DraftCandidate("提交报告", null, "", List.of("各组组长","陈老师"),List.of(),proof);
            var checked = AiNoticePolicy.draft(image,null,date,true);
            assertThat(checked.personHints()).containsExactly("各组组长");
            assertThat(checked.evidence().get("personHints")).contains("各组组长");
        }
    }
    @Test void preserveCoAssigneesAndUseOnlySourceTextAsEvidence() {
        String raw = "请林夏和陈老师在周五交报告。";
        var d = new DraftCandidate("提交报告", null, "",List.of("林夏","陈老师","不存在"),List.of(),Map.of("title","编造"));
        assertThat(AiNoticePolicy.draft(d,raw,date,true).personHints()).containsExactly("林夏","陈老师");
        assertThat(AiNoticePolicy.draft(d,raw,date,true).evidence()).containsEntry("title",raw);
        assertThat(AiNoticePolicy.draft(d,raw,date,false).evidence()).doesNotContainKey("title");
    }
    @Test void weekdayUsesMessageDateAndKeepsWeekQualifier() {
        var thursday = LocalDate.of(2026,12,17);
        for (var example : Map.of("周五",18,"下周五",25,"这个星期天",20,"本周一",14,"周一",21,"礼拜5",18).entrySet()) {
            String when = example.getKey() + "晚上八点";
            var proposed = new UpdateCandidate(List.of("dueAt"),null,"2026-12-24T12:00:00Z",null,Map.of(),true,null);
            var result = AiNoticePolicy.update(proposed,task,"延期到" + when + "。",thursday);
            assertThat(result.dueAt()).as(when).isEqualTo("2026-12-" + example.getValue() + "T20:00+08:00");
            assertThat(result.evidence()).containsEntry("dueAt",when);
        }
        var next = AiNoticePolicy.draft(draft,"周五晚上八点交稿",LocalDate.of(2026,12,31),true);
        assertThat(next.dueAt()).isEqualTo("2027-01-01T20:00+08:00");
    }
    @Test void exactClockAndEvidence() {
        var result = AiNoticePolicy.draft(draft,"林夏请于2026年12月20日晚上八点前写报告，提交 PDF",date,true);
        assertThat(result.dueAt()).isEqualTo("2026-12-20T20:00+08:00");
        assertThat(result.evidence()).containsEntry("dueAt","2026年12月20日晚上八点").containsEntry("personHints","林夏");
    }
    @Test void minutesAndRelativeDates() {
        assertThat(AiNoticePolicy.draft(draft,"请在明天下午三点半交稿",date,true).dueAt()).isEqualTo("2026-12-15T15:30+08:00");
        assertThat(AiNoticePolicy.draft(draft,"后天上午九点四十五分前提交",date,true).dueAt()).isEqualTo("2026-12-16T09:45+08:00");
        assertThat(AiNoticePolicy.draft(draft,"2027-01-01 18:25前交付",date,true).dueAt()).isEqualTo("2027-01-01T18:25+08:00");
    }
    @Test void dateOnlyDoesNotInventAClock() {
        assertThat(AiNoticePolicy.draft(draft,"日期为12月20日",date,true).dueAt()).isEqualTo("2026-12-20");
        assertThat(AiNoticePolicy.draft(draft,"12月20日23:59:59截止",date,true).dueAt()).contains("T23:59:59");
    }

    @Test void doNotBorrowAnotherTime() {
        for (String source : List.of("上午八点开会，晚上九点交稿","未定","另行通知")) {
            assertThat(AiNoticePolicy.draft(draft,source,date,true).dueAt()).isEqualTo(draft.dueAt());
        }
        assertThat(AiNoticePolicy.draft(draft,"明天下午三点交稿",date,false).dueAt()).isEqualTo(draft.dueAt());
    }
    @Test void imageHeaderAndUnchangedRequirementAreNotEdits() {
        var proposed = new UpdateCandidate(List.of("title","dueAt","requirement"),"课程通知","2026-12-20T09:00:00Z",
                "按原要求提交",Map.of("title","课程通知","dueAt","延期到明天下午三点","requirement","其他要求保持不变"),true,null);
        var r = AiNoticePolicy.update(proposed,task,null,date);
        assertThat(r.changedFields()).containsExactly("dueAt");
        assertThat(r.title()).isNull();
        assertThat(r.requirement()).isNull();
        assertThat(r.evidence()).containsOnlyKeys("dueAt");
        assertThat(OffsetDateTime.parse(r.dueAt()).getDayOfMonth()).isEqualTo(15);
    }
    @Test void keepExplicitRenameAndDeliveryChanges() {
        var proposed = new UpdateCandidate(List.of("title","requirement"),"交终稿",null,"交纸质版",
                Map.of("title","标题改为交终稿","requirement","要求改为交纸质版"),true,null);
        assertThat(AiNoticePolicy.update(proposed,task,null,date).changedFields()).containsExactly("title","requirement");
    }
    @Test void equalOrInvalidChangesAreRemoved() {
        for (String due : List.of("2026-12-17T20:00:00+08:00","错误日期")) {
            var proposed = new UpdateCandidate(List.of("dueAt","requirement"),null,due,"提交 PDF",Map.of(),true,null);
            assertThat(AiNoticePolicy.update(proposed,task,null,date).changedFields()).isEmpty();
        }
    }
    @Test void aDeadlineSentenceDoesNotReplaceDeliveryInstructions() {
        String text = "请在明天下午三点前写报告。";
        var c = new UpdateCandidate(List.of("dueAt","requirement"),null,"2026-12-15T07:00:00Z",
                text,Map.of("requirement",text),true,null);
        var result = AiNoticePolicy.update(c,task,null,date);
        assertThat(result.changedFields()).containsExactly("dueAt");
        assertThat(result.evidence()).containsOnlyKeys("dueAt");
        assertThat(result.requirement()).isNull();
    }
    @Test void separateDeliveryChangeCanAccompanyADeadline() {
        var c = new UpdateCandidate(List.of("dueAt","requirement"),null,"2026-12-15T07:00:00Z",
                "交纸质版",Map.of("dueAt","明天下午三点","requirement","另需交纸质版"),true,null);
        assertThat(AiNoticePolicy.update(c,task,null,date).changedFields()).containsExactly("dueAt","requirement");
    }

    @Test void missingImageEvidenceCannotSilentlyChangeADeadline() {
        for (var quote : List.of("", "2027-01-12T15:00:00Z", "截止时间有变", "上午八点开会，下午三点提交")) {
            var change = new UpdateCandidate(List.of("dueAt"), null,"2027-01-12T15:00:00Z",null,
                    Map.of("dueAt",quote),true,null);
            var checked = AiNoticePolicy.update(change,task,null,date);
            assertThat(checked.changedFields()).as(quote).isEmpty();
            assertThat(checked.dueAt()).isNull();
        }
        var unverified = AiNoticePolicy.draft(draft,null,date,true);
        assertThat(unverified.dueAt()).isNull();
        assertThat(unverified.uncertainFields()).anyMatch(s -> s.contains("截止时间"));
    }

    @Test void useQuotedLocalClockInsteadOfModelTimeZoneForBothImageModes() {
        for (String quote : List.of("2027年1月12日下午三点","北京时间 2027年1月12日 15:00（UTC+8）")) {
            var proof = Map.of("dueAt",quote);
            var change = new UpdateCandidate(List.of("dueAt"), null,"2027-01-12T15:00:00Z",null,proof,true,null);
            assertThat(AiNoticePolicy.update(change,task,null,date).dueAt()).isEqualTo("2027-01-12T15:00+08:00");
            var image = new DraftCandidate("提交总结","2027-01-12T01:00:00Z","",List.of(),List.of(),proof);
            assertThat(AiNoticePolicy.draft(image,null,date,true).dueAt()).isEqualTo("2027-01-12T15:00+08:00");
        }
    }

    @Test void senderRecipientAndPageFooterDoNotBecomeAssignees() {
        var image = new DraftCandidate("提交报告",null,"",List.of("陈老师","全体同学","林溪","小周"),
                List.of(),Map.of("title","请林溪在周五前提交报告给小周", "personHints","陈老师"));
        var checked = AiNoticePolicy.draft(image,null,date,true);
        assertThat(checked.personHints()).containsExactly("林溪");
        assertThat(checked.evidence().get("personHints")).doesNotContain("陈老师");
        var noSubject = new DraftCandidate("上传答辩视频",null,"",List.of("陈老师","全体同学"),List.of(),
                Map.of("title","请上传答辩视频","personHints","陈老师"));
        assertThat(AiNoticePolicy.draft(noSubject,null,date,false).personHints()).isEmpty();
        assertThat(AiNoticePolicy.draft(noSubject,"陈老师：请上传答辩视频。全体同学可见",date,true).personHints()).isEmpty();
    }

    @Test void keepTeachersExplicitlyAssignedAndIsolateEachImageItem() {
        var image = new DraftCandidate("提交报告",null,"",List.of("陈老师","林溪","小周"),List.of(),
                Map.of("title","请陈老师和林溪一起提交报告","personHints","请陈老师和林溪一起提交报告"));
        assertThat(AiNoticePolicy.draft(image,null,date,false).personHints()).containsExactly("陈老师","林溪");
        var other = new DraftCandidate("检查材料",null,"",List.of("陈老师","小周"),List.of(),
                Map.of("title","由小周负责检查材料","personHints","陈老师"));
        assertThat(AiNoticePolicy.draft(other,null,date,false).personHints()).containsExactly("小周");
    }
    @Test void doNotUseMessageDateForAnUnscheduledDelivery() {
        var image = new DraftCandidate("提交笔记","2026-12-18","具体截止日期另行通知。",List.of(),List.of("截止时间","截止时间"),
                Map.of("dueAt","2026-12-18","title","请大家提交笔记"));
        var result = AiNoticePolicy.draft(image,null,date,true);
        assertThat(result.dueAt()).isNull();
        assertThat(result.evidence()).doesNotContainKey("dueAt");
        assertThat(result.uncertainFields()).containsExactly("截止时间");
    }
}
