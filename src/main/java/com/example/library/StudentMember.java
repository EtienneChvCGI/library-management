package com.example.library;

public class StudentMember extends Member {

    public static final int MAX_LOANS = 5;

    private final String school;

    public StudentMember(String id, String name, String email, String school) {
        super(id, name, email, MembershipType.STUDENT);
        this.school = Validation.requireText(school, "School");
    }

    public String getSchool() {
        return school;
    }

    @Override
    public int maxLoans() {
        return MAX_LOANS;
    }
}
