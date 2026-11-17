package com.aicm.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ModuleCodeTest {

    @Test
    void mapsBackendModulesToDesignCodes() {
        assertThat(Arrays.stream(ModuleCode.values()).map(ModuleCode::designCode))
                .containsExactly("AICM-2", "AICM-3", "AICM-4", "AICM-5", "AICM-6", "AICM-7", "AICM-8");
    }
}

