package com.aicm.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class WebPages implements WebMvcConfigurer {
    // Never forward unknown API paths to the HTML shell.
    static final String[] ROUTES = {"/", "/account", "/tasks", "/notifications", "/ai",
        "/collaboration", "/governance", "/admin", "/admin/appeals", "/admin/history",
        "/admin/takeovers", "/admin/accounts", "/admin/invitations", "/admin/status"};

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        for (String path : ROUTES) registry.addViewController(path).setViewName("forward:/index.html");
    }
}
