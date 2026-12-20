package com.campuscore.teaching;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * GBK-02/03: weighted gradebook maths, kept free of the database so it can be unit-tested.
 * <ul>
 *   <li>Each category's percentage is points earned over points possible, counting only assignments that are
 *       graded or past due (an overdue item with no submission counts as zero).</li>
 *   <li>Categories with nothing counted yet are left out and the remaining weights are re-scaled to 100.</li>
 *   <li>Assignments with no category form an "Other" category weighted with whatever the categories leave
 *       unassigned (or equally with the rest when the weights already add up to 100).</li>
 * </ul>
 */
public final class Gradebook {
    private Gradebook() {}

    public record Category(Long id, String name, BigDecimal weight) {}
    /** score == null means not graded; counts means graded or overdue. */
    public record Item(long assignmentId, Long categoryId, BigDecimal maxPoints, BigDecimal score, boolean counts) {}
    public record CategoryScore(Long categoryId, String name, BigDecimal weight, BigDecimal earned, BigDecimal possible, BigDecimal percent) {}
    public record Result(List<CategoryScore> categories, BigDecimal percent, String suggestedGrade) {}

    private static final Object[][] CUTOFFS = {
            {93, "A"}, {90, "A-"}, {87, "B+"}, {83, "B"}, {80, "B-"}, {77, "C+"}, {73, "C"}, {70, "C-"}, {60, "D"}, {0, "F"}};

    public static Result compute(List<Category> categories, List<Item> items) {
        List<Category> cats = new ArrayList<>(categories);
        BigDecimal assigned = cats.stream().map(Category::weight).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean hasUncategorised = items.stream().anyMatch(i -> i.categoryId() == null);
        if (hasUncategorised) {
            BigDecimal rest = BigDecimal.valueOf(100).subtract(assigned);
            BigDecimal w = cats.isEmpty() ? BigDecimal.valueOf(100)
                    : rest.signum() > 0 ? rest : assigned.divide(BigDecimal.valueOf(cats.size()), 4, RoundingMode.HALF_UP);
            cats.add(new Category(null, "Other", w));
        }
        List<CategoryScore> scores = new ArrayList<>();
        BigDecimal weighted = BigDecimal.ZERO, weightUsed = BigDecimal.ZERO;
        for (Category c : cats) {
            BigDecimal earned = BigDecimal.ZERO, possible = BigDecimal.ZERO;
            for (Item i : items) {
                if (!Objects.equals(i.categoryId(), c.id()) || !i.counts()) continue;
                possible = possible.add(i.maxPoints());
                if (i.score() != null) earned = earned.add(i.score());
            }
            BigDecimal pct = possible.signum() == 0 ? null : earned.multiply(BigDecimal.valueOf(100)).divide(possible, 2, RoundingMode.HALF_UP);
            scores.add(new CategoryScore(c.id(), c.name(), c.weight(), earned, possible, pct));
            if (pct != null) {
                weighted = weighted.add(pct.multiply(c.weight()));
                weightUsed = weightUsed.add(c.weight());
            }
        }
        BigDecimal total = weightUsed.signum() == 0 ? null : weighted.divide(weightUsed, 2, RoundingMode.HALF_UP);
        return new Result(scores, total, total == null ? null : letter(total));
    }

    public static String letter(BigDecimal percent) {
        for (Object[] c : CUTOFFS) {
            if (percent.compareTo(BigDecimal.valueOf((Integer) c[0])) >= 0) return (String) c[1];
        }
        return "F";
    }
}
