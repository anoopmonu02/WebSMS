package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.GradeScale;
import com.smsweb.sms.models.exam.GradeScaleBand;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** The arithmetic of a result: percentage, grade band and rank. */
final class ResultRules {
    private ResultRules() {
    }

    static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal percent(BigDecimal obtained, BigDecimal max) {
        if (max == null || max.signum() == 0) {
            return money(BigDecimal.ZERO);
        }
        return obtained.multiply(BigDecimal.valueOf(100)).divide(max, 2, RoundingMode.HALF_UP);
    }

    /**
     * The band with the highest minimum the percentage reaches; null when it is below every band.
     * Bands such as 81-90 and 91-100 therefore keep 90.5 in the lower one.
     */
    static String band(GradeScale scale, BigDecimal percent) {
        if (scale == null) {
            return null;
        }
        return scale.getBands().stream().filter(b -> percent.compareTo(b.getMinPercent()) >= 0)
                .max(Comparator.comparing(GradeScaleBand::getMinPercent))
                .map(GradeScaleBand::getGradeLabel).orElse(null);
    }

    /** Ranks passed students by percentage; equal percentages share a rank and none is skipped (1, 1, 2). */
    static List<ResultData.Student> ranked(List<ResultData.Student> students, Integer topN) {
        if (topN == null || topN <= 0) {
            return students;
        }
        /* The distinct percentages of the passed students, best first: a student's rank is the place in this list. */
        List<BigDecimal> places = students.stream().filter(s -> "PASS".equals(s.result()))
                .map(ResultData.Student::percent).distinct().sorted(Comparator.reverseOrder()).toList();
        return students.stream().map(s -> {
            if (!"PASS".equals(s.result())) return s;
            /* Every percentage has two decimals, so equals() sees equal ones as the same. */
            int rank = places.indexOf(s.percent()) + 1;
            return rank <= topN ? s.withRank(rank) : s;
        }).toList();
    }
}
