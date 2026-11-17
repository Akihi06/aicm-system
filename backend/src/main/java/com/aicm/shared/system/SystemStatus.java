package com.aicm.shared.system;

public record SystemStatus(
        DependencyStatus application,
        DependencyStatus database,
        DependencyStatus ai
) {
}

