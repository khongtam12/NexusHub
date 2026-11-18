-- docs/knowledge-completion-plan.md GĐ6: lượt xem và phản hồi bài Help Center.

-- Lượt xem gộp theo ngày: request xem bài chỉ tăng bộ đếm trong bộ nhớ,
-- HelpCenterViewCounter ghi dồn xuống đây theo chu kỳ (upsert cộng dồn).
CREATE TABLE help_center_article_daily_views (
    id         VARCHAR(255) NOT NULL PRIMARY KEY,
    tenant_id  VARCHAR(255) NOT NULL,
    content_id VARCHAR(255) NOT NULL,
    stat_date  DATE         NOT NULL,
    view_count BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_hc_daily_views_content_date UNIQUE (content_id, stat_date)
);

CREATE INDEX idx_hc_daily_views_tenant_date ON help_center_article_daily_views (tenant_id, stat_date);

-- 👍/👎 ẩn danh: mỗi khách (visitor_id sinh ở trình duyệt) giữ một phiếu cho mỗi bài,
-- bấm lại thì đổi phiếu chứ không cộng thêm.
CREATE TABLE help_center_article_feedback (
    id         VARCHAR(255)                   NOT NULL PRIMARY KEY,
    tenant_id  VARCHAR(255)                   NOT NULL,
    content_id VARCHAR(255)                   NOT NULL,
    visitor_id VARCHAR(64)                    NOT NULL,
    helpful    BOOLEAN                        NOT NULL,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    CONSTRAINT uq_hc_feedback_content_visitor UNIQUE (content_id, visitor_id)
);

CREATE INDEX idx_hc_feedback_tenant_updated ON help_center_article_feedback (tenant_id, updated_at);
