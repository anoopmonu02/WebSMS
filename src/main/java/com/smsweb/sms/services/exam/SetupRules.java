package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.ResultType;

import java.math.BigDecimal;
import java.util.*;

/** The checks of a class exam setup (build plan section 6, rules 2 to 5). */
public final class SetupRules {
    private static final BigDecimal LIMIT = new BigDecimal("9999");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private SetupRules() {
    }

    /** What the rules need to know about a subject of the master list. */
    public record SubjectInfo(String name, ResultType type) {
    }

    public static void check(SetupData data, Map<Long, SubjectInfo> subjects, Set<Long> partIds) {
        BigDecimal percent = data.passPercent();
        if (percent == null || percent.signum() < 0 || percent.compareTo(HUNDRED) > 0 || percent.scale() > 2) {
            fail("Pass percent must be a number from 0 to 100.");
        }
        if (data.rollNoStart() == null || data.rollNoStart() < 1 || data.rollNoStart() > 9_999_999) {
            fail("Enter the first roll number (1 or more).");
        }
        if (data.rankTopN() != null && (data.rankTopN() < 1 || data.rankTopN() > 1000)) {
            fail("Ranks must be from 1 to 1000, or blank for no ranks.");
        }
        List<SetupData.SubjectRow> rows = data.subjects() == null ? List.of() : data.subjects();
        if (rows.isEmpty()) {
            fail("Add at least one subject.");
        }
        Map<String, SetupData.Group> groups = new HashMap<>();
        Set<String> groupNames = new HashSet<>();
        for (SetupData.Group group : data.groups() == null ? List.<SetupData.Group>of() : data.groups()) {
            String name = ExamText.required(group.name(), "Optional group name", 100);
            if (!groupNames.add(name.toLowerCase(Locale.ROOT))) {
                fail("Two optional groups are named " + name + ".");
            }
            if (group.chooseCount() == null || group.chooseCount() < 1) {
                fail("Group " + name + ": choose at least 1 subject.");
            }
            groups.put(group.key(), group);
        }

        Set<Long> used = new HashSet<>();
        Map<String, Integer> inGroup = new HashMap<>();
        for (SetupData.SubjectRow row : rows) {
            SubjectInfo subject = subjects.get(row.subjectId());
            if (subject == null) {
                fail("Choose a subject in every row.");
            }
            String name = subject.name();
            if (!used.add(row.subjectId())) {
                fail(name + " is added twice.");
            }
            if (row.optional()) {
                if (!groups.containsKey(row.groupKey())) {
                    fail(name + " is optional, so choose its optional group.");
                }
                inGroup.merge(row.groupKey(), 1, Integer::sum);
            }
            boolean graded = subject.type() == ResultType.GRADE;
            boolean fromMarks = !graded || "FROM_MARKS".equals(row.gradeEntry());
            if (graded) {
                if (!"FROM_MARKS".equals(row.gradeEntry()) && !"DIRECT".equals(row.gradeEntry())) {
                    fail(name + ": choose how its grade is entered.");
                }
                if (row.gradeScaleId() == null && data.gradeScaleId() == null) {
                    fail(name + " is graded, so choose a grade scale for it or for the grade.");
                }
            }
            if (!fromMarks) {
                continue;
            }
            List<SetupData.Part> parts = row.parts() == null ? List.of() : row.parts();
            if (parts.isEmpty()) {
                fail(name + ": add at least one paper.");
            }
            BigDecimal total = BigDecimal.ZERO;
            Set<Long> seen = new HashSet<>();
            for (SetupData.Part part : parts) {
                if (part.partId() == null || !partIds.contains(part.partId())) {
                    fail(name + ": choose the paper type.");
                }
                if (!seen.add(part.partId())) {
                    fail(name + " has the same paper type twice.");
                }
                marks(part.maxMarks(), name + ": maximum marks");
                if (part.maxMarks().signum() == 0) {
                    fail(name + ": maximum marks must be more than 0.");
                }
                total = total.add(part.maxMarks());
                if (!graded) {
                    marks(part.passMarks(), name + ": paper pass marks");
                    if (part.passMarks().compareTo(part.maxMarks()) > 0) {
                        fail(name + ": paper pass marks are more than its maximum marks.");
                    }
                }
                if ("COMPONENTS".equals(part.entryMode())) {
                    checkComponents(name, part);
                } else if (!"TOTAL".equals(part.entryMode())) {
                    fail(name + ": choose how marks are entered.");
                }
            }
            if (!graded) {
                marks(row.passMarks(), name + ": subject pass marks");
                if (row.passMarks().compareTo(total) > 0) {
                    fail(name + ": subject pass marks are more than its total marks (" + plain(total) + ").");
                }
            }
        }
        groups.forEach((key, group) -> {
            int needed = group.chooseCount() + 1;
            if (inGroup.getOrDefault(key, 0) < needed) {
                fail("Group " + group.name().trim() + " needs at least " + needed + " optional subjects.");
            }
        });
    }

    private static void checkComponents(String subject, SetupData.Part part) {
        List<SetupData.Component> items = part.components() == null ? List.of() : part.components();
        if (items.isEmpty()) {
            fail(subject + ": add the questions or items of the paper.");
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (SetupData.Component item : items) {
            ExamText.required(item.label(), subject + ": item name", 50);
            marks(item.maxMarks(), subject + ": item marks");
            sum = sum.add(item.maxMarks());
        }
        if (sum.compareTo(part.maxMarks()) != 0) {
            fail(subject + ": the items add up to " + plain(sum) + ", but the paper has "
                    + plain(part.maxMarks()) + " marks.");
        }
    }

    private static void marks(BigDecimal value, String field) {
        if (value == null) {
            fail(field + " is required.");
        }
        if (value.signum() < 0 || value.compareTo(LIMIT) > 0 || value.stripTrailingZeros().scale() > 2) {
            fail(field + " must be from 0 to 9999, with at most two decimals.");
        }
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static void fail(String message) {
        throw new IllegalArgumentException(message);
    }
}
