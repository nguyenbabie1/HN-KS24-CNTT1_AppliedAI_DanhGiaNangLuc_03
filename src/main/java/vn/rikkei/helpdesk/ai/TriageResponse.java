package vn.rikkei.helpdesk.ai;

import java.util.List;

public record TriageResponse(String category, String priority, List<ArticleSummary> articles,
                             String replyDraft, boolean needsReview, String model) {

    public record ArticleSummary(Long id, String title) {
    }
}
