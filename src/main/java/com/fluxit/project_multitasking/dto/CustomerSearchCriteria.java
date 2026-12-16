package com.fluxit.project_multitasking.dto;

public record CustomerSearchCriteria(
    String customerId,
    String firstName,
    String lastName,
    String company,
    String city,
    String country,
    String email
) {}