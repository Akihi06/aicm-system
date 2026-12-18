package com.aicm.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.aicm.ai.AiModels.DraftCandidate;
import com.aicm.ai.AiModels.Extraction;
import com.aicm.ai.AiModels.ParseOutcome;
import com.aicm.ai.AiModels.UpdateCandidate;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.content.Media;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import com.aicm.task.application.TaskException;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;

@Service
public class AiParseService {
    private static final Logger log = LoggerFactory.getLogger(AiParseService.class);
    private final InferenceJobs chatModel;
    private final ObjectMapper objectMapper;
    private final BeanOutputConverter<Extraction> extractionConverter = new BeanOutputConverter<>(Extraction.class);
    private final BeanOutputConverter<UpdateCandidate> updateConverter = new BeanOutputConverter<>(UpdateCandidate.class);

    public AiParseService(InferenceJobs chatModel, ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
    }

    public ParseOutcome parseText(String rawContent, LocalDate sourceDate) {
        try {
            Extraction extraction = extractionConverter.convert(call(textPrompt(rawContent, sourceDate), extractionConverter.getJsonSchema()));
            List<DraftCandidate> drafts = extraction == null || extraction.drafts() == null ? List.of() : extraction.drafts().stream().limit(20).toList();
            return drafts.isEmpty() ? ParseOutcome.failure("AI-NO-RESULT", "没有识别到可用事项") : ParseOutcome.success(drafts);
        } catch (TaskException ex) { throw ex; }
        catch (Exception exception) {
            log.warn("AI text extraction failed: {}", exception.getClass().getSimpleName());
            return ParseOutcome.failure("AI-UNAVAILABLE", "AI 暂时不可用，原文已保留，请稍后重试或手动创建事项");
        }
    }

    public ParseOutcome parseImage(byte[] image, String mediaType, LocalDate sourceDate) {
        try {
            UserMessage message = UserMessage.builder().text(textPrompt("图片中的通知文字。不要把头像、发送人、页脚或可见范围当作分工。群聊里的文件名、格式等补充说明写入对应事项的 requirement。"
                    + "提问和回复须合并理解，单独的疑问不能当成指令。不得把文件命名要求再拆成事项或另配时间。"
                    + "有多个独立交付动作时分别保留。" + IMAGE_QUOTES, sourceDate))
                    .media(new Media(MimeTypeUtils.parseMimeType(mediaType), new ByteArrayResource(image))).build();
            OllamaOptions options = structuredOptions(extractionConverter.getJsonSchema(), true);
            String response = chatModel.call(new Prompt(List.of(message), options), true);
            Extraction extraction;
            try {
                extraction = extractionConverter.convert(response);
            } catch (RuntimeException malformed) {
                // A local vision model can repeat a field up to the JSON token limit.
                // Never issue a second paid request or retry a cancelled/failed call.
                if (!chatModel.localOnly() || response == null || response.stripTrailing().endsWith("}"))
                    throw malformed;
                String retry = "只提取聊天气泡中的任务。标题用动作加交付物，不要用群名、发信人或栏目名。格式和文件命名归入对应的要求。"
                        + "只保留正文明确指派的执行人。没有事项时 drafts 为空。原消息日期为"
                        + (sourceDate == null ? LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")) : sourceDate)
                        + "。" + IMAGE_QUOTES;
                UserMessage compact = UserMessage.builder().text(retry).media(message.getMedia()).build();
                extraction = extractionConverter.convert(chatModel.call(new Prompt(List.of(compact),options),true));
            }
            List<DraftCandidate> drafts = extraction == null || extraction.drafts() == null ? List.of() : extraction.drafts().stream().limit(20).toList();
            drafts = AiNoticePolicy.attachNamingNote(drafts);
            return drafts.isEmpty() ? ParseOutcome.failure("AI-NO-RESULT", "图片中没有识别到可用事项") : ParseOutcome.success(drafts);
        } catch (TaskException ex) { throw ex; }
        catch (Exception exception) {
            log.warn("AI image extraction failed: {}", exception.getClass().getSimpleName());
            return ParseOutcome.failure("AI-UNAVAILABLE", "AI 暂时无法识别图片，截图已保留，请稍后重试或手动创建事项");
        }
    }

    public UpdateCandidate parseUpdate(String rawContent, LocalDate sourceDate, String currentJson) {
        String prompt = updatePrompt(rawContent, sourceDate, currentJson);
        try { return updateConverter.convert(call(prompt, updateConverter.getJsonSchema())); }
        catch (TaskException ex) { throw ex; }
        catch (Exception exception) { log.warn("AI update analysis failed: {}", exception.getClass().getSimpleName()); return null; }
    }

    public UpdateCandidate parseUpdateImage(byte[] image, String mediaType, LocalDate sourceDate, String currentJson) {
        try {
            UserMessage message = UserMessage.builder()
                    .text(updatePrompt("补充通知在所附图片中，请读取图片内容。" + IMAGE_QUOTES, sourceDate, currentJson))
                    .media(new Media(MimeTypeUtils.parseMimeType(mediaType), new ByteArrayResource(image)))
                    .build();
            String response = chatModel.call(new Prompt(List.of(message), structuredOptions(updateConverter.getJsonSchema(), true)), true);
            return updateConverter.convert(response);
        } catch (TaskException ex) { throw ex; }
        catch (Exception exception) {
            log.warn("AI image update analysis failed: {}", exception.getClass().getSimpleName());
            return null;
        }
    }

    private String updatePrompt(String rawContent, LocalDate sourceDate, String currentJson) {
        return """
                你是事项更新助手。用户已经明确选中了下方“当前事项”，补充通知中的“该事项”“此任务”“上述工作”均指这个当前事项，应判断 related=true；只有明确谈论其他对象时才 related=false。
                只提取明确要求修改的字段：修改标题对应 title；调整、延期或提前截止时间对应 dueAt；修改内容或交付要求对应 requirement。
                允许字段仅为 title、dueAt、requirement。禁止修改执行人、执行方式、状态、所属空间和权限。没有修改的字段返回 null，且不要加入 changedFields。
                不相关或没有明确变更时 related=false 且 changedFields 为空。仅在 evidence 中逐字引用对应字段的通知原文，不要输出解释。
                通知的页眉、主题、落款不是新的事项标题。只有明确改名时才建议标题，并在依据中保留改名指令及新名称。原样保留的要求不要列为变化。
                日期使用带时区 ISO-8601；只有日期没有时间时只输出 YYYY-MM-DD，不得补写时刻；无法确定返回 null。
                明确写出几点时按该时刻整点计算，不得推迟到这一小时的末尾。相对日期按原消息日期、北京时间换算。
                原消息日期：%s
                当前事项：%s
                补充通知：%s
                """.formatted(sourceDate == null ? LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")) : sourceDate, currentJson, rawContent);
    }

    private String call(String prompt, String schema) {
        OllamaOptions options = structuredOptions(schema, false);
        String response = chatModel.call(new Prompt(prompt, options), false);
        return response;
    }

    private OllamaOptions structuredOptions(String schema, boolean image) {
        try {
            Map<String, Object> format = objectMapper.readValue(schema, new TypeReference<>() {});
            allowStringMapValues(format);
            configureExtractionSchema(format);
            configureUpdateSchema(format);
            if (image) requireImageQuotes(format);
            return OllamaOptions.builder().format(format).build();
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("AI output schema is invalid", exception);
        }
    }

    @SuppressWarnings("unchecked")
    private void allowStringMapValues(Object node) {
        if (node instanceof Map<?, ?> raw) {
            Map<String, Object> object = (Map<String, Object>) raw;
            if ("object".equals(object.get("type"))
                    && !object.containsKey("properties")
                    && Boolean.FALSE.equals(object.get("additionalProperties"))) {
                object.put("additionalProperties", Map.of("type", "string"));
            }
            object.values().forEach(this::allowStringMapValues);
        } else if (node instanceof List<?> values) {
            values.forEach(this::allowStringMapValues);
        }
    }

    @SuppressWarnings("unchecked")
    private void configureExtractionSchema(Map<String, Object> schema) {
        Object propertiesValue = schema.get("properties");
        if (!(propertiesValue instanceof Map<?, ?> properties)
                || !(properties.get("drafts") instanceof Map<?, ?> rawDrafts)) {
            return;
        }
        Map<String, Object> drafts = (Map<String, Object>) rawDrafts;
        if (!(drafts.get("items") instanceof Map<?, ?> rawItem)) {
            return;
        }
        Map<String, Object> item = (Map<String, Object>) rawItem;
        schema.put("required", List.of("drafts"));
        drafts.put("minItems", 0);
        drafts.put("maxItems", 20);
        item.put("required", List.of("title", "dueAt", "requirement", "personHints", "uncertainFields", "evidence"));
        if (item.get("properties") instanceof Map<?, ?> rawFields
                && rawFields.get("dueAt") instanceof Map<?, ?> rawDueAt) {
            Map<String, Object> dueAt = (Map<String, Object>) rawDueAt;
            dueAt.remove("type");
            dueAt.put("anyOf", List.of(Map.of("type", "string"), Map.of("type", "null")));
        }
    }

    @SuppressWarnings("unchecked")
    private void configureUpdateSchema(Map<String, Object> schema) {
        if (!(schema.get("properties") instanceof Map<?, ?> rawFields)
                || !rawFields.containsKey("changedFields")
                || !rawFields.containsKey("related")) {
            return;
        }
        Map<String, Object> fields = (Map<String, Object>) rawFields;
        // Free-form explanations can exhaust the output budget before the JSON is closed.
        fields.remove("explanation");
        schema.put("additionalProperties", false);
        schema.put("required", List.of("changedFields", "title", "dueAt", "requirement", "evidence", "related"));
        fields.put("evidence", Map.of("type","object","additionalProperties",false,
                "properties",Map.of("title",Map.of("type","string"),"dueAt",Map.of("type","string"),
                                    "requirement",Map.of("type","string"))));
        for (String fieldName : List.of("title", "dueAt", "requirement")) {
            if (fields.get(fieldName) instanceof Map<?, ?> rawField) {
                Map<String, Object> field = (Map<String, Object>) rawField;
                field.remove("type");
                field.put("anyOf", List.of(Map.of("type", "string"), Map.of("type", "null")));
            }
        }
        if (fields.get("changedFields") instanceof Map<?, ?> rawChanged) {
            Map<String, Object> changed = (Map<String, Object>) rawChanged;
            changed.put("maxItems", 3);
            changed.put("items", Map.of("type", "string", "enum", List.of("title", "dueAt", "requirement")));
        }
    }

    // Use the same evidence contract for local structured decoding and cloud JSON.
    @SuppressWarnings("unchecked")
    private void requireImageQuotes(Map<String,Object> schema) {
        var fields = (Map<String,Object>) schema.get("properties");
        boolean create = fields.containsKey("drafts");
        if (create) {
            var drafts = (Map<String,Object>) fields.get("drafts");
            fields = (Map<String,Object>) ((Map<String,Object>) drafts.get("items")).get("properties");
        }
        if (create) {
            // Keep the decoder from repeating uncertainty notes until a response is truncated.
            fields.put("uncertainFields", Map.of("type","array","maxItems",4,
                    "items",Map.of("type","string","enum", List.of("标题","截止时间","交付要求","执行人"))));
            fields.put("personHints", Map.of("type","array","maxItems",20,"items",Map.of("type","string")));
        }
        var quotes = new java.util.LinkedHashMap<String,Object>();
        for (String key : List.of("title","dueAt","requirement","personHints")) {
            if (create || !key.equals("personHints")) quotes.put(key,Map.of("type","string"));
        }
        fields.put("evidence",Map.of("type","object","additionalProperties",false,
                "properties",quotes,"required",List.copyOf(quotes.keySet())));
    }

    private static final String IMAGE_QUOTES = """
            图片中的日期和时刻按北京时间（+08:00）读取，不要转换成 UTC。evidence.dueAt 必须逐字抄录对应日期和时刻，保留上午、下午等词，不能写 ISO 时间。没有依据的字段在 evidence 中填空字符串。
            """;

    private String textPrompt(String rawContent, LocalDate sourceDate) {
        return """
                你是事项提取助手。把通知拆成1至20条事项草稿。
                通常一个明确动作只生成一条；只有原文明示多个彼此独立的动作时才拆分。禁止重复、换一种说法后重复，或为了达到数量上限而多生成。
                如果原文没有可执行事项，drafts 返回空数组。每条只输出 title、dueAt、requirement、personHints、uncertainFields、evidence。
                标题最多100字，要求最多2000字。dueAt 使用带时区 ISO-8601；若只明确日期，只输出 YYYY-MM-DD，不得补写时刻；不明确则 null。
                requirement 记录标题之外的交付条件、负责人说明等；没有额外要求时返回空字符串。
                personHints 只记录本条事项明确要求执行的人名或角色，保留原文称谓。排除仅发通知、落款、收件或被抄送的人。没有明确执行人则返回空数组，不自行对应系统成员。
                evidence.title 必须摘录包含动作和对象的原文。evidence.personHints 摘录明确分工的原句，不要只抄发信人。多条事项分别核对执行人和时间。
                缺失、模糊、歧义字段必须写入 uncertainFields。evidence 的键使用对应字段名，值必须逐字截取通知原文中的最短依据，绝不能填写归一化后的日期或自行改写。严禁编造。
                明确写出几点时按该时刻整点计算，不得推迟到这一小时的末尾。相对日期按原消息日期、北京时间换算。
                原消息日期：%s
                通知：%s
                """.formatted(sourceDate == null ? LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")) : sourceDate, rawContent);
    }
}
