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
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;

@Service
public class AiParseService {
    private static final Logger log = LoggerFactory.getLogger(AiParseService.class);
    private final OllamaChatModel chatModel;
    private final ObjectMapper objectMapper;
    private final BeanOutputConverter<Extraction> extractionConverter = new BeanOutputConverter<>(Extraction.class);
    private final BeanOutputConverter<UpdateCandidate> updateConverter = new BeanOutputConverter<>(UpdateCandidate.class);

    public AiParseService(OllamaChatModel chatModel, ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
    }

    public ParseOutcome parseText(String rawContent, LocalDate sourceDate) {
        try {
            Extraction extraction = extractionConverter.convert(call(textPrompt(rawContent, sourceDate), extractionConverter.getJsonSchema()));
            List<DraftCandidate> drafts = extraction == null || extraction.drafts() == null ? List.of() : extraction.drafts().stream().limit(20).toList();
            return drafts.isEmpty() ? ParseOutcome.failure("AI-NO-RESULT", "没有识别到可用事项") : ParseOutcome.success(drafts);
        } catch (Exception exception) {
            log.warn("Local AI text extraction failed: {}", exception.getMessage());
            return ParseOutcome.failure("AI-UNAVAILABLE", "本地 AI 暂时不可用，原文已保留，请稍后重试或手动创建事项");
        }
    }

    public ParseOutcome parseImage(byte[] image, String mediaType, LocalDate sourceDate) {
        try {
            UserMessage message = UserMessage.builder().text(textPrompt("图片中的通知文字", sourceDate))
                    .media(new Media(MimeTypeUtils.parseMimeType(mediaType), new ByteArrayResource(image))).build();
            OllamaOptions options = structuredOptions(extractionConverter.getJsonSchema());
            ChatResponse response = chatModel.call(new Prompt(List.of(message), options));
            Extraction extraction = extractionConverter.convert(response.getResult().getOutput().getText());
            List<DraftCandidate> drafts = extraction == null || extraction.drafts() == null ? List.of() : extraction.drafts().stream().limit(20).toList();
            return drafts.isEmpty() ? ParseOutcome.failure("AI-NO-RESULT", "图片中没有识别到可用事项") : ParseOutcome.success(drafts);
        } catch (Exception exception) {
            log.warn("Local AI image extraction failed: {}", exception.getMessage());
            return ParseOutcome.failure("AI-UNAVAILABLE", "本地 AI 暂时无法识别图片，截图已保留，请稍后重试或手动创建事项");
        }
    }

    public UpdateCandidate parseUpdate(String rawContent, LocalDate sourceDate, String currentJson) {
        String prompt = """
                你是事项更新助手。用户已经明确选中了下方“当前事项”，补充通知中的“该事项”“此任务”“上述工作”均指这个当前事项，应判断 related=true；只有明确谈论其他对象时才 related=false。
                只提取明确要求修改的字段：修改标题对应 title；调整、延期或提前截止时间对应 dueAt；修改内容或交付要求对应 requirement。
                允许字段仅为 title、dueAt、requirement。禁止修改执行人、执行方式、状态、所属空间和权限。没有修改的字段返回 null，且不要加入 changedFields。
                不相关或没有明确变更时 related=false 且 changedFields 为空。不得猜测；每个建议字段给出原文 evidence。
                日期使用带时区 ISO-8601；只有日期没有时间时使用该日期23:59:59+08:00；无法确定返回 null。
                原消息日期：%s
                当前事项：%s
                补充通知：%s
                """.formatted(sourceDate == null ? "未提供" : sourceDate, currentJson, rawContent);
        try { return updateConverter.convert(call(prompt, updateConverter.getJsonSchema())); }
        catch (Exception exception) { log.warn("Local AI update analysis failed: {}", exception.getMessage()); return null; }
    }

    private String call(String prompt, String schema) {
        OllamaOptions options = structuredOptions(schema);
        ChatResponse response = chatModel.call(new Prompt(prompt, options));
        return response.getResult().getOutput().getText();
    }

    private OllamaOptions structuredOptions(String schema) {
        try {
            Map<String, Object> format = objectMapper.readValue(schema, new TypeReference<>() {});
            allowStringMapValues(format);
            configureExtractionSchema(format);
            configureUpdateSchema(format);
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
        schema.put("required", List.of("changedFields", "title", "dueAt", "requirement", "evidence", "related", "explanation"));
        for (String fieldName : List.of("title", "dueAt", "requirement")) {
            if (fields.get(fieldName) instanceof Map<?, ?> rawField) {
                Map<String, Object> field = (Map<String, Object>) rawField;
                field.remove("type");
                field.put("anyOf", List.of(Map.of("type", "string"), Map.of("type", "null")));
            }
        }
        if (fields.get("changedFields") instanceof Map<?, ?> rawChanged) {
            Map<String, Object> changed = (Map<String, Object>) rawChanged;
            changed.put("items", Map.of("type", "string", "enum", List.of("title", "dueAt", "requirement")));
        }
    }

    private String textPrompt(String rawContent, LocalDate sourceDate) {
        return """
                你是事项提取助手。把通知拆成1至20条事项草稿。
                通常一个明确动作只生成一条；只有原文明示多个彼此独立的动作时才拆分。禁止重复、换一种说法后重复，或为了达到数量上限而多生成。
                如果原文没有可执行事项，drafts 返回空数组。每条只输出 title、dueAt、requirement、personHints、uncertainFields、evidence。
                标题最多100字，要求最多2000字。dueAt 使用带时区 ISO-8601；若只明确日期，使用当天23:59:59+08:00；不明确则 null。
                requirement 记录标题之外的交付条件、负责人说明等；没有额外要求时返回空字符串。
                personHints 必须记录原文出现的姓名或角色，但不自行对应系统成员。
                缺失、模糊、歧义字段必须写入 uncertainFields。evidence 的键使用对应字段名，值必须逐字截取通知原文中的最短依据，绝不能填写归一化后的日期或自行改写。严禁编造。
                原消息日期：%s
                通知：%s
                """.formatted(sourceDate == null ? "未提供" : sourceDate, rawContent);
    }
}
