package com.aicm.governance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class AdminBootstrap implements ApplicationRunner {
    private static final Logger log=LoggerFactory.getLogger(AdminBootstrap.class);
    private final JdbcTemplate jdbc;private final String username;
    public AdminBootstrap(JdbcTemplate jdbc,@Value("${aicm.governance.admin-username:}")String username){this.jdbc=jdbc;this.username=username;}
    @Override public void run(ApplicationArguments args){if(username==null||username.isBlank())return;int changed=jdbc.update("UPDATE accounts SET platform_role='SYSTEM_ADMIN' WHERE username=? AND status='ACTIVE'",username.trim());if(changed==1)log.info("Offline-configured system administrator role applied");else log.warn("Configured system administrator account was not found");}
}
