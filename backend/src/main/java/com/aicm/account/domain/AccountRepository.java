package com.aicm.account.domain;

import java.util.Optional;

public interface AccountRepository {

    Optional<Account> findByUsername(String username);

    Optional<Account> findById(String id);

    boolean existsByUsername(String username);

    void save(Account account);

    boolean updateCredentials(String id, long expectedVersion, String passwordHash, String recoveryCodeHash);
}
