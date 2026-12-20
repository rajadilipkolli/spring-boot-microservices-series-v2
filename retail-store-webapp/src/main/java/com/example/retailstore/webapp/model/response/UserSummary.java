package com.example.retailstore.webapp.model.response;

public record UserSummary(
        String username, String email, String firstName, String lastName, String tenantId) {}
