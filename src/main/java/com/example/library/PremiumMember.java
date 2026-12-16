package com.example.library;

import java.time.LocalDate;

public class PremiumMember extends Member {

    public static final int MAX_LOANS = 10;

    private final LocalDate subscriptionEnd;

    public PremiumMember(String id, String name, String email, LocalDate subscriptionEnd) {
        super(id, name, email, MembershipType.PREMIUM);
        this.subscriptionEnd = Validation.requireNonNull(subscriptionEnd, "Subscription end");
    }

    public LocalDate getSubscriptionEnd() {
        return subscriptionEnd;
    }

    @Override
    public int maxLoans() {
        return MAX_LOANS;
    }
}
