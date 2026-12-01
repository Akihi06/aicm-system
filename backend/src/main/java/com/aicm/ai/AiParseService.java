package com.aicm.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.stereotype.Service;

@Service
public class AiParseService {

    private static final Logger log = LoggerFactory.getLogger(AiParseService.class);

    private final OllamaChatModel chatModel;
    private final BeanOutputConverter<AiDraft> converter =
            new BeanOutputConverter<>(AiDraft.class);

    public AiParseService(OllamaChatModel chatModel) {
        this.chatModel = chatModel;
    }

    public AiParseResult safeParse(String rawContent) {
        try {
            return AiParseResult.success(parse(rawContent));
        } catch (Exception e) {
            log.warn("AI 解析失败，降级为手动填写", e);
            return AiParseResult.fallback("AI 暂时不可用，请手动填写事项");
        }
    }

    private AiDraft parse(String rawContent) {
        String prompt = """
                你是事项解析助手。从用户提供的原始内容中提取事项信息。
                要求：
                1. 标题不超过 50 字；
                2. 截止日期格式为 yyyy-MM-dd HH:mm:ss，无法确定时返回 null；
                3. 不要编造原文不存在的信息；
                4. 无法识别的字段返回 null。

                原始内容：
                %s
                """.formatted(rawContent);

        OllamaChatOptions options = OllamaChatOptions.builder()
                .format(converter.getJsonSchema())
                .build();

        ChatResponse response = chatModel.call(new Prompt(prompt, options));
        String text = response.getResult().getOutput().getText();
        log.debug("Ollama 原始返回: {}", text);
        return converter.convert(text);
    }
}
