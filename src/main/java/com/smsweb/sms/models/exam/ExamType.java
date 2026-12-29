package com.smsweb.sms.models.exam;

public enum ExamType {
    HALF_YEARLY("Half Yearly"), ANNUAL("Annual"), TERM("Term"), OTHER("Other");

    private final String label;

    ExamType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
