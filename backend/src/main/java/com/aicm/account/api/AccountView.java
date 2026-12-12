package com.aicm.account.api;

import com.aicm.account.domain.Account;

public record AccountView(String id, String username) {

    static AccountView from(Account account) {
        return new AccountView(account.id(), account.username());
    }
}
