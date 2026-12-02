package com.aicm.account.infrastructure;

import com.aicm.account.domain.Account;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface AccountMapper {

    @Select("""
            SELECT account_id AS id, username, password_hash AS passwordHash,
                   recovery_code_hash AS recoveryCodeHash, credential_version AS credentialVersion,
                   status, created_at AS createdAt
            FROM accounts
            WHERE username = #{username}
            """)
    Account findByUsername(String username);

    @Select("""
            SELECT account_id AS id, username, password_hash AS passwordHash,
                   recovery_code_hash AS recoveryCodeHash, credential_version AS credentialVersion,
                   status, created_at AS createdAt
            FROM accounts
            WHERE account_id = #{id}
            """)
    Account findById(String id);

    @Select("SELECT COUNT(*) > 0 FROM accounts WHERE username = #{username}")
    boolean existsByUsername(String username);

    @Insert("""
            INSERT INTO accounts (
                account_id, username, password_hash, recovery_code_hash,
                credential_version, status, created_at
            ) VALUES (
                #{id}, #{username}, #{passwordHash}, #{recoveryCodeHash},
                #{credentialVersion}, #{status}, #{createdAt}
            )
            """)
    void insert(Account account);

    @Update("""
            UPDATE accounts
            SET password_hash = #{passwordHash}, recovery_code_hash = #{recoveryCodeHash},
                credential_version = credential_version + 1
            WHERE account_id = #{id} AND credential_version = #{expectedVersion}
            """)
    int updateCredentials(
            @Param("id") String id,
            @Param("expectedVersion") long expectedVersion,
            @Param("passwordHash") String passwordHash,
            @Param("recoveryCodeHash") String recoveryCodeHash
    );
}
