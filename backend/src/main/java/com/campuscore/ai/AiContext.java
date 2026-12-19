package com.campuscore.ai;

import java.util.List;

/**
 * A snapshot of the signed-in user's own data that the assistant may use (AI-01). The
 * same snapshot drives the offline summary when Claude is not available (AI-03).
 */
public record AiContext(String role, String name, String today, List<String> profile, List<String> classes,
                        List<String> upcoming, List<String> overdue, List<String> recentResults,
                        List<String> toGrade) {

    public String render() {
        StringBuilder sb = new StringBuilder();
        sb.append("Today: ").append(today).append('\n');
        sb.append("User: ").append(name).append(" (").append(role).append(")\n");
        section(sb, "Profile", profile);
        section(sb, "Classes this term", classes);
        section(sb, "Due in the next 14 days", upcoming);
        section(sb, "Overdue and not submitted", overdue);
        section(sb, "Recent results", recentResults);
        section(sb, "Work waiting to be graded", toGrade);
        return sb.toString();
    }

    private static void section(StringBuilder sb, String title, List<String> lines) {
        if (lines == null || lines.isEmpty()) return;
        sb.append('\n').append(title).append(":\n");
        lines.forEach(l -> sb.append("- ").append(l).append('\n'));
    }
}
