package iuh.fit.knowledgeservice.service;

import java.util.Map;
import java.util.Optional;

/**
 * User-facing explanation for a run that kept no page because every page was skipped. Picks the most
 * common skip reason so the message tells the user what actually went wrong (sign-in wall, JavaScript-only
 * page...) instead of a generic "could not be synchronized".
 */
public record SyncFailureReason(String code, String message) {

    static final SyncFailureReason LOGIN_REQUIRED = new SyncFailureReason("CRAWL_LOGIN_REQUIRED",
            "The page requires signing in, so its content could not be read.");
    static final SyncFailureReason JS_REQUIRED = new SyncFailureReason("CRAWL_JS_REQUIRED",
            "The page needs JavaScript to show its content, which the crawler cannot run.");
    static final SyncFailureReason BLOCKED = new SyncFailureReason("CRAWL_BLOCKED",
            "The site blocked automated access to its pages.");
    static final SyncFailureReason ROBOTS_DISALLOWED = new SyncFailureReason("CRAWL_ROBOTS_DISALLOWED",
            "The site's robots.txt does not allow these pages to be crawled.");
    static final SyncFailureReason NO_USEFUL_CONTENT = new SyncFailureReason("CRAWL_NO_USEFUL_CONTENT",
            "No page had enough readable content to add to the knowledge base.");

    /**
     * @param skipReasons skipped pages counted by reason, as collected in {@code RunCounters.skipReasons}
     * @param failed      pages that errored; when they outnumber the skips the generic failure is kept
     */
    public static Optional<SyncFailureReason> fromSkips(Map<String, Integer> skipReasons, int failed) {
        if (skipReasons == null || skipReasons.isEmpty()) {
            return Optional.empty();
        }
        int skipped = skipReasons.values().stream().mapToInt(Integer::intValue).sum();
        if (skipped <= failed) {
            return Optional.empty();
        }
        return skipReasons.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(entry -> forReason(entry.getKey()));
    }

    static SyncFailureReason forReason(String reason) {
        return switch (reason) {
            case "LOGIN_REQUIRED" -> LOGIN_REQUIRED;
            case "JS_REQUIRED" -> JS_REQUIRED;
            case "BOT_CHALLENGE" -> BLOCKED;
            case "ROBOTS_DISALLOWED" -> ROBOTS_DISALLOWED;
            default -> NO_USEFUL_CONTENT;
        };
    }
}
