package com.aicm.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiParseRequest(
        @NotBlank(message = "原始内容不能为空")
        @Size(max = 4000, message = "原始内容过长")
        String rawContent
) {
}
