package com.campuscore.ai;

/** AI-03: a deterministic, rule-based summary used when Claude is not configured or reachable. */
final class OfflineAdvisor {
    private OfflineAdvisor() {}

    static String answer(AiContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("The AI service isn't available right now, so here is a summary of your current data.\n");
        if (ctx.role().equals("administrator")) {
            sb.append('\n');
            ctx.profile().forEach(l -> sb.append("- ").append(l).append('\n'));
            return sb.toString().trim();
        }
        if (!ctx.overdue().isEmpty()) {
            sb.append("\n**Overdue — do these first:**\n");
            ctx.overdue().forEach(l -> sb.append("- ").append(l).append('\n'));
        }
        if (!ctx.upcoming().isEmpty()) {
            sb.append("\n**Coming up (next 14 days):**\n");
            ctx.upcoming().stream().limit(8).forEach(l -> sb.append("- ").append(l).append('\n'));
        }
        if (!ctx.toGrade().isEmpty()) {
            sb.append("\n**Waiting for grading:**\n");
            ctx.toGrade().forEach(l -> sb.append("- ").append(l).append('\n'));
        }
        if (ctx.overdue().isEmpty() && ctx.upcoming().isEmpty() && ctx.toGrade().isEmpty()) {
            sb.append("\nNothing is due in the next two weeks.");
            if (!ctx.classes().isEmpty()) {
                sb.append(" Your classes:\n");
                ctx.classes().forEach(l -> sb.append("- ").append(l).append('\n'));
            }
        }
        return sb.toString().trim();
    }
}
