package com.aicm.account.application;

public class CredentialUpdateConflictException extends RuntimeException {
    public CredentialUpdateConflictException() { super("凭据已被更新，请重新操作"); }
}
