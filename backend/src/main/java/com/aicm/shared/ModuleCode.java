package com.aicm.shared;

public enum ModuleCode {
    ACCOUNT("AICM-2"),
    TASK("AICM-3"),
    SPACE("AICM-4"),
    AI("AICM-5"),
    GOVERNANCE("AICM-6"),
    NOTIFICATION_AND_AUDIT("AICM-7"),
    DATA_AND_FOUNDATION("AICM-8");

    private final String designCode;

    ModuleCode(String designCode) {
        this.designCode = designCode;
    }

    public String designCode() {
        return designCode;
    }
}

