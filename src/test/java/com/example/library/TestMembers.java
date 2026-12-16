package com.example.library;

import java.time.LocalDate;

/** Builds the member subclass that matches a type, with valid fields. */
final class TestMembers {

    private TestMembers() {
    }

    static Member create(MembershipType type) {
        return switch (type) {
            case REGULAR -> new RegularMember("R1", "Rita", "rita@example.com");
            case STUDENT -> new StudentMember("S1", "Sam", "sam@univ.fr", "Université de Nantes");
            case PREMIUM -> new PremiumMember("P1", "Paul", "paul@example.com", LocalDate.of(2027, 12, 31));
        };
    }
}
