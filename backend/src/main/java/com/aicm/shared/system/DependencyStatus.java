package com.aicm.shared.system;

public record DependencyStatus(String status, String detail) {

    public static DependencyStatus up(String detail) {
        return new DependencyStatus("UP", detail);
    }

    public static DependencyStatus down(String detail) {
        return new DependencyStatus("DOWN", detail);
    }
}

