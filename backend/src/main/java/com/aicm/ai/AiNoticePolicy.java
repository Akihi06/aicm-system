package com.aicm.ai;

import com.aicm.ai.AiModels.DraftCandidate;
import com.aicm.ai.AiModels.UpdateCandidate;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reconcile model output with the notice before persisting a draft or a suggestion. */
final class AiNoticePolicy {
    private AiNoticePolicy() {}

    private static final ZoneOffset LOCAL = ZoneOffset.ofHours(8);
    private static final String NUMBER = "(?:\\d{1,2}|[零〇一二两三四五六七八九十]{1,3})";
    private static final Pattern WEEKDAY = Pattern.compile(
            "(?<![上下每])([本这下上]?)(?:个)?(?:周|星期|礼拜)([一二三四五六日天1-7])(?:的)?\\s*$");
    private static final Pattern CLOCK = Pattern.compile(
            "(?:(?<![\\d:：])|(?<=(?:周|星期|礼拜)[1-7])(?=[上中下早晚凌傍]))"
            + "(?:(?:(\\d{4})[年/-])?(\\d{1,2})[月/-](\\d{1,2})[日号]?|([今明后]天))?"
            + "\\s*(凌晨|早上|上午|中午|下午|傍晚|晚上)?\\s*(" + NUMBER + ")"
            + "(?:[:：](\\d{2})(?:[:：](\\d{2}))?|[点时](?:钟|(半)|(" + NUMBER + ")分?)?)"
            + "(?![\\d:：]|间|候|长|区|段|差|左右|多|刻)");
    private static final Pattern RENAME = Pattern.compile(
            "(?:标题|名称|名字|题目).{0,10}(?:修改|改为|更名|变更|改成|调整|更新|换成|设为)|"
            + "(?:修改|变更|调整|更新|重命名).{0,6}(?:标题|名称|名字|题目)|更名为|改名为|重命名为|新标题");
    private static final Pattern KEEP = Pattern.compile("(?:不变|保持原|不做调整|不作调整|不修改|无需修改|照旧|维持原)");
    private static final Pattern DATE_ONLY = Pattern.compile("仅(?:仅)?(?:修改|调整|变更|更改)?(?:截止)?(?:时间|日期|期限)|只(?:改|调整|修改)(?:截止)?(?:时间|日期|期限)");
    private static final Pattern DELIVERY = Pattern.compile(
            "格式|附件|文档|纸质|电子版|字数|页数|份数|命名规则|文件名|签字|盖章|提交至|提交到|上传至|上传到|发送至|"
            + "发到|邮箱|平台|链接|打印|附上|补交|增加|新增|改用|另需|还需|要求.{0,6}(?:调整|改成|改为|修改|更新)|"
            + "(?i:PDF|DOCX?|PPTX?|XLSX?|ZIP|JPG|PNG)");

    // A naming clarification can be attached only to one unambiguous delivery.
    static List<DraftCandidate> attachNamingNote(List<DraftCandidate> drafts) {
        if (drafts.size() != 2) return drafts;
        for (int i=0; i<2; i++) {
            var note=drafts.get(i);
            var main=drafts.get(1-i);
            if (note.title()==null || main.title()==null || note.evidence()==null
                    || !main.title().matches(".*(提交|上交|上传|交付|报送|发送).*")
                    || !note.title().matches("^(文件命名|文件名|附件命名|附件名)(要求|规则|格式|需|应|必须|要|按|包含|写|[:：]).*")
                    || note.evidence().containsKey("dueAt")) continue;
            String quote=note.evidence().getOrDefault("title","");
            if (quote==null || !quote.matches(".*(文件名|附件名|命名).*")
                    || (quote+note.title()+note.requirement()).matches("(?s).*(提交|整理|上交|上传|修改|重命名|另行|负责|截止|制定|检查|发布|发送).*")) continue;
            if (note.personHints()!=null && note.personHints().stream().anyMatch(h->h!=null && !h.isBlank()
                    && (main.personHints()==null || !main.personHints().contains(h)) && quote.contains(h))) continue;
            String detail=note.requirement()==null || note.requirement().isBlank()?note.title():note.requirement();
            String requirement=main.requirement()==null?"":main.requirement().strip();
            if (!requirement.contains(detail)) requirement=requirement.isEmpty()?detail:requirement+"。"+detail;
            if (requirement.length()>2000) continue;
            var evidence=new LinkedHashMap<String,String>();
            if (main.evidence()!=null) evidence.putAll(main.evidence());
            evidence.putIfAbsent("requirement",quote);
            return List.of(new DraftCandidate(main.title(),main.dueAt(),requirement,main.personHints(),
                    main.uncertainFields(),evidence));
        }
        return drafts;
    }

    private static int number(String s) {
        if (s == null) return 0;
        if (Character.isDigit(s.charAt(0))) return Integer.parseInt(s);
        String digits = s.replace('两','二').replace('〇','零');
        int n = 0;
        for (char ch : digits.toCharArray()) {
            if (ch == '十') n = (n == 0 ? 1 : n) * 10;
            else if (n >= 10 && n % 10 == 0) n += "零一二三四五六七八九".indexOf(ch);
            else n = n * 10 + "零一二三四五六七八九".indexOf(ch);
        }
        return n;
    }

    private record Deadline(String iso, String quote) {}

    // Only a single explicit clock is safe to apply. Never transfer one task's time to another.
    private static Deadline deadline(String text, String proposed, LocalDate sourceDate) {
        if (proposed == null || proposed.isBlank() || text == null || text.isBlank()) return null;
        Matcher m = CLOCK.matcher(text);
        if (!m.find()) return null;
        var match = m.toMatchResult();
        if (m.find()) return null;
        if (match.group(5) == null && match.group(7) == null && !match.group().contains("点")) return null;
        try {
            int hour = number(match.group(6));
            String period = match.group(5);
            if (period != null) {
                if (hour > 12) return null;
                if ("晚上".equals(period) && hour == 12) return null;
                if (List.of("下午","傍晚","晚上").contains(period) && hour < 12) hour += 12;
                if ("中午".equals(period) && hour < 6) hour += 12;
                if ("凌晨".equals(period) && hour == 12) hour = 0;
            } else if (hour <= 12 && match.group(7) == null) {
                int parsed = OffsetDateTime.parse(proposed).withOffsetSameInstant(LOCAL).getHour();
                if (parsed % 12 != hour % 12) return null;
                hour = parsed;
            }
            String prefix = "";
            LocalDate day;
            if (match.group(4) != null && sourceDate != null) {
                day = sourceDate.plusDays("今明后".indexOf(match.group(4).charAt(0)));
            } else if (match.group(1) != null) {
                day = LocalDate.of(number(match.group(1)), number(match.group(2)), number(match.group(3)));
            } else {
                if (proposed == null) return null;
                day = OffsetDateTime.parse(proposed).withOffsetSameInstant(LOCAL).toLocalDate();
                if (match.group(2) != null) {
                    day = LocalDate.of(day.getYear(), number(match.group(2)), number(match.group(3)));
                } else if (sourceDate != null) {
                    var weekday = WEEKDAY.matcher(text.substring(0, match.start()));
                    if (weekday.find()) {
                        prefix = weekday.group();
                        int target = "一二三四五六日天".indexOf(weekday.group(2)) + 1;
                        target = target == 0 ? number(weekday.group(2)) : Math.min(target, 7);
                        int shift = target - sourceDate.getDayOfWeek().getValue();
                        day = sourceDate.plusDays(switch (weekday.group(1)) {
                            case "下" -> shift + 7;
                            case "上" -> shift - 7;
                            case "本", "这" -> shift;
                            default -> Math.floorMod(shift, 7);
                        });
                    }
                }
            }
            int minute = match.group(9) != null ? 30 : number(match.group(7)) + number(match.group(10));
            var at = day.atTime(hour, minute, number(match.group(8))).atOffset(LOCAL);
            return new Deadline(at.toString(), (prefix + match.group()).strip());
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    private static Map<String,String> quotes(Map<String,String> evidence, String raw) {
        var result = new LinkedHashMap<String,String>();
        if (evidence != null) evidence.forEach((key, value) -> {
            if (value != null && !value.isBlank() && (raw == null || raw.contains(value))) result.put(key,value);
        });
        return result;
    }

    private static final Pattern GROUP_SUBJECT = Pattern.compile(
            "(?:^|[，。！：\\s]|请)((?:各(?:小)?组|每(?:个)?(?:小)?组)(?:组长|负责人|代表))(?=在|于|须|需|务必|负责|提交|完成|上交|上传|[，：\\s]|$)");

    private static String precision(String source, String value) {
        if (value == null || source == null || CLOCK.matcher(source).find()) return value;
        if (!Pattern.compile("[0-9]{1,2}月[0-9]{1,2}|[0-9]{4}[-/][0-9]{1,2}[-/][0-9]{1,2}|明天|后天|今天|周[一二三四五六日天]|星期[一二三四五六日天]").matcher(source).find()) return value;
        try { return OffsetDateTime.parse(value).withOffsetSameInstant(LOCAL).toLocalDate().toString(); }
        catch (DateTimeException ignored) { return value; }
    }

    static DraftCandidate draft(DraftCandidate d, String raw, LocalDate date, boolean single) {
        var proof = quotes(d.evidence(),raw);
        var hints = d.personHints() == null ? List.<String>of() : d.personHints().stream()
                .filter(h -> h != null && !h.isBlank() && (raw == null || raw.contains(h)))
                .distinct().toList();
        if (raw != null) {
            if (d.title() != null && raw.contains(d.title())) proof.putIfAbsent("title",d.title());
            // A paraphrased title can still be checked against a short, single-task notice.
            if (single && !raw.isBlank() && raw.length() <= 200)
                proof.putIfAbsent("title",raw.strip());
            if (d.requirement() != null && !d.requirement().isBlank() && raw.contains(d.requirement()))
                proof.putIfAbsent("requirement",d.requirement());
            hints.stream().filter(h -> h != null && !h.isBlank() && raw.contains(h)).findFirst()
                    .ifPresent(h -> proof.putIfAbsent("personHints",h));
        }
        // A sender's display name alone is not evidence of an assignment.
        String attribution = proof.getOrDefault("personHints","");
        String action = proof.getOrDefault("title","");
        String context = single && raw != null ? raw : action + "\n" + attribution;
        var subject = GROUP_SUBJECT.matcher(context);
        if (subject.find()) {
            String role = subject.group(1);
            boolean conflictingRole = false;
            while (subject.find()) if (!role.equals(subject.group(1))) conflictingRole = true;
            if (!conflictingRole) {
                var supported = new java.util.LinkedHashSet<String>();
                supported.add(role);
                for (String hint : hints) {
                    if (!role.contains(hint) && (action.contains(hint) ||
                            (attribution.contains(role) && attribution.contains(hint)) ||
                            (raw != null && raw.contains(hint) && !raw.matches("(?s).*" +
                                Pattern.quote(hint) + "\\s*$")))) supported.add(hint);
                }
                hints = List.copyOf(supported);
                if (!attribution.contains(role)) proof.put("personHints",role);
            }
        }
        String scope = single && raw != null ? raw : proof.getOrDefault("dueAt",action);
        Deadline time = deadline(scope, d.dueAt(), date);
        if (time != null) proof.put("dueAt",time.quote());
        return new DraftCandidate(d.title(), time == null ? precision(scope, d.dueAt()) : time.iso(), d.requirement(),
                hints, d.uncertainFields(), proof);
    }

    static UpdateCandidate update(UpdateCandidate c, Map<String,String> current, String raw, LocalDate date) {
        if (c == null || !c.related() || c.changedFields() == null) return c;
        var proof = quotes(c.evidence(), raw);
        var fields = new ArrayList<String>();
        String title = null, requirement = null, due = null;
        String scope = raw == null ? String.join(" ",proof.values()) : raw;
        boolean onlyTime = DATE_ONLY.matcher(scope).find();
        String rename = raw == null ? proof.getOrDefault("title","") : raw;
        if (!onlyTime && c.changedFields().contains("title") && different(c.title(),current.get("title"))
                && RENAME.matcher(rename).find() && rename.contains(c.title().strip())) {
            title = c.title().strip();
            fields.add("title");
        }
        if (c.changedFields().contains("dueAt")) {
            // Image models sometimes put the deadline sentence under the wrong evidence key.
            String source = raw == null ? proof.getOrDefault("dueAt",scope) : raw;
            Deadline time = deadline(source, c.dueAt(), date);
            String iso = time == null ? precision(source, c.dueAt()) : time.iso();
            if (time != null) proof.put("dueAt",time.quote());
            if (iso != null && !iso.isBlank()) {
                try {
                    String normalized = iso.length()==10 ? LocalDate.parse(iso).toString() : OffsetDateTime.parse(iso).toInstant().toString();
                    if (!normalized.equals(current.get("dueAt"))) {
                        fields.add("dueAt");
                        due = iso;
                    }
                } catch (DateTimeException ignored) {
                    // A malformed timestamp must never turn into a request to clear the deadline.
                }
            }
        }
        String clause = proof.getOrDefault("requirement",raw == null ? "" : raw);
        boolean mentionsTime = c.changedFields().contains("dueAt") || CLOCK.matcher(clause).find();
        String separate = clause.replace(current.getOrDefault("title",""),"");
        boolean hasDelivery = DELIVERY.matcher(separate).find();
        if (!onlyTime && c.changedFields().contains("requirement") && different(c.requirement(),current.get("requirement"))
                && !KEEP.matcher(clause).find() && (!mentionsTime || hasDelivery)
                && (clause.contains(c.requirement().strip()) || hasDelivery)) {
            requirement = c.requirement().strip();
            fields.add("requirement");
        }
        proof.keySet().retainAll(fields);
        return new UpdateCandidate(fields,title,due,requirement,proof,true,
                fields.isEmpty() ? "没有可确认的字段变化，请核对通知或手动修改" : c.explanation());
    }

    private static boolean different(String value, String existing) {
        return value != null && !value.isBlank() && !value.strip().equals(existing == null ? "" : existing.strip());
    }
}
