package com.example.library;

import java.math.BigDecimal;

public class Fine {

    private final String id;
    private final BigDecimal amount;
    private boolean paid;

    public Fine(String id, BigDecimal amount) {
        this.id = Validation.requireText(id, "Fine id");
        this.amount = Money.requireNonNegative(amount, "Fine amount");
    }

    public String getId() {
        return id;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public boolean isPaid() {
        return paid;
    }

    public void pay() {
        if (paid) {
            throw new IllegalStateException("Fine " + id + " is already paid");
        }
        paid = true;
    }

    @Override
    public String toString() {
        return "Fine{id='" + id + "', amount=" + amount + ", paid=" + paid + '}';
    }
}
