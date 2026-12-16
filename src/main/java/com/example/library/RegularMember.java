package com.example.library;

public class RegularMember extends Member {

    public static final int MAX_LOANS = 3;

    public RegularMember(String id, String name, String email) {
        super(id, name, email, MembershipType.REGULAR);
    }

    @Override
    public int maxLoans() {
        return MAX_LOANS;
    }
}
