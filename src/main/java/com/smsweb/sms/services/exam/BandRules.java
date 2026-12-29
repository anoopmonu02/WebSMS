package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.ScaleType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Rules for the percentage bands of a scale.
 * Both scale types: 0 to 100, min not above max, no overlap.
 * Grade scales must also cover 0 to 100: a band may start at most 1 above the
 * end of the one below, so both 81-90 / 91-100 and 81-90.99 / 91-100 are accepted.
 */
final class BandRules {
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ONE = BigDecimal.ONE;

    private BandRules() {
    }

    /** Returns the bands ordered from highest to lowest, or throws with a readable reason. */
    static List<BandInput> validate(ScaleType type, List<BandInput> input) {
        List<BandInput> bands = new ArrayList<>();
        if (input != null) {
            input.stream().filter(b -> b != null && !b.isEmpty()).forEach(bands::add);
        }
        if (bands.isEmpty()) {
            throw new IllegalArgumentException("Add at least one band.");
        }
        for (BandInput b : bands) {
            String label = ExamText.required(b.getGradeLabel(), "Grade / division label", 20);
            if (b.getMinPercent() == null || b.getMaxPercent() == null) {
                throw new IllegalArgumentException(label + ": enter both From % and To %.");
            }
            if (b.getMinPercent().signum() < 0 || b.getMaxPercent().compareTo(HUNDRED) > 0) {
                throw new IllegalArgumentException(label + ": percentages must be between 0 and 100.");
            }
            if (b.getMinPercent().compareTo(b.getMaxPercent()) > 0) {
                throw new IllegalArgumentException(label + ": From % is higher than To %.");
            }
            if (b.getMinPercent().stripTrailingZeros().scale() > 2
                    || b.getMaxPercent().stripTrailingZeros().scale() > 2) {
                throw new IllegalArgumentException(label + ": use at most 2 decimal places.");
            }
        }
        bands.sort(Comparator.comparing(BandInput::getMinPercent));
        for (int i = 1; i < bands.size(); i++) {
            BandInput lower = bands.get(i - 1);
            BandInput upper = bands.get(i);
            if (upper.getMinPercent().compareTo(lower.getMaxPercent()) <= 0) {
                throw new IllegalArgumentException("Bands " + lower.getGradeLabel().trim() + " and "
                        + upper.getGradeLabel().trim() + " overlap.");
            }
            if (type == ScaleType.GRADE && upper.getMinPercent().subtract(lower.getMaxPercent()).compareTo(ONE) > 0) {
                throw new IllegalArgumentException("There is a gap between " + lower.getGradeLabel().trim()
                        + " and " + upper.getGradeLabel().trim() + ".");
            }
        }
        if (type == ScaleType.GRADE && (bands.get(0).getMinPercent().signum() != 0
                || bands.get(bands.size() - 1).getMaxPercent().compareTo(HUNDRED) != 0)) {
            throw new IllegalArgumentException("A grade scale must cover 0 to 100.");
        }
        java.util.Collections.reverse(bands);
        return bands;
    }
}
