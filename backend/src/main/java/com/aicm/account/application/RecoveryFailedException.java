package com.aicm.account.application;

public class RecoveryFailedException extends RuntimeException {
    public RecoveryFailedException() { super("账号或恢复码无效"); }
}
