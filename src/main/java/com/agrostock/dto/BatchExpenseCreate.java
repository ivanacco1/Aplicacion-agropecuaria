package com.agrostock.dto;

public record BatchExpenseCreate(
    String batch_id,
    String expense_type,
    String description,
    Double amount,
    String expense_date
) {}
