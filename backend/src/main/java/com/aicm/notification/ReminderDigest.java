package com.aicm.notification;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;

public record ReminderDigest(List<Line> items, int more) {
    public record Entry(String title, Instant due, LocalDate day) { public Entry(String title,Instant due){ this(title,due,null); } }
    public record Line(String title, String deadline, String relative) {}
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.of("Asia/Shanghai"));
    static ReminderDigest build(List<Entry> rows, Instant now) {
        if(rows.stream().anyMatch(row->row.title()==null)) return new ReminderDigest(List.of(),0);
        var lines=rows.stream().limit(8).map(row->new Line(label(row.title()),row.day()==null ? FORMAT.format(row.due()) : row.day()+" 当天截止",
                relative(now,row.due()))).toList();
        return new ReminderDigest(lines,rows.size()-lines.size());
    }
    private static String label(String raw) {
        String title=raw.replaceAll("[\\p{Cc}\\p{Cf}\\p{Z}]+"," ").strip()
                .replace('.','。').replace('@','＠').replace(':','：').replace('/','／')
                .replace('<','＜').replace('>','＞');
        if(title.isBlank()) return "未命名事项";
        return title.codePointCount(0,title.length())>60?title.substring(0,title.offsetByCodePoints(0,60))+"…":title;
    }
    private static String relative(Instant now, Instant due) {
        long minutes=Duration.between(now,due).abs().toMinutes();
        String prefix=due.isBefore(now)?"已逾期":"剩余";
        if(minutes==0) return prefix+"不足 1 分钟";
        return prefix+(minutes>=60?" "+minutes/60+" 小时":"")+(minutes%60==0?"":" "+minutes%60+" 分钟");
    }
    public String text(String publicUrl){
        if(items.isEmpty()) return "有事项即将截止或已逾期，请登录 AICM 消息中心查看。可以在提醒设置中关闭邮件。";
        var out=new StringBuilder("以下事项需要关注（北京时间，按发送时计算）\n");
        for(var line:items) out.append("\n「").append(line.title()).append("」\n截止 ")
                .append(line.deadline()).append(" · ").append(line.relative()).append("\n");
        if(more>0) out.append("\n另有 ").append(more).append(" 项，请在消息中心查看。\n");
        out.append("\n登录 AICM 消息中心查看详情或更改提醒设置");
        if (publicUrl != null && publicUrl.matches("https://[A-Za-z0-9.-]+(?::[0-9]{1,5})?/?")) {
            out.append("\n").append(publicUrl.replaceFirst("/$", "")).append("/notifications");
        }
        return out.toString();
    }
}
