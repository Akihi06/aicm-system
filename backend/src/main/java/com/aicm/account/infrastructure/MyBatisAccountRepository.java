package com.aicm.account.infrastructure;

import com.aicm.account.domain.Account;
import com.aicm.account.domain.AccountRepository;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisAccountRepository implements AccountRepository {

    private final AccountMapper accountMapper;

    MyBatisAccountRepository(AccountMapper accountMapper) {
        this.accountMapper = accountMapper;
    }

    @Override
    public Optional<Account> findByUsername(String username) {
        return Optional.ofNullable(accountMapper.findByUsername(username));
    }

    @Override
    public Optional<Account> findById(String id) {
        return Optional.ofNullable(accountMapper.findById(id));
    }

    @Override
    public boolean existsByUsername(String username) {
        return accountMapper.existsByUsername(username);
    }

    @Override
    public void save(Account account) {
        accountMapper.insert(account);
    }

    @Override
    public boolean updateCredentials(String id, long expectedVersion, String passwordHash, String recoveryCodeHash) {
        return accountMapper.updateCredentials(id, expectedVersion, passwordHash, recoveryCodeHash) == 1;
    }
}
