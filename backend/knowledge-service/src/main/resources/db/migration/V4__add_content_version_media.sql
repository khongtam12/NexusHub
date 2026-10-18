CREATE TABLE knowledge_content_version_media (
    id character varying(255) NOT NULL,
    version_id character varying(255) NOT NULL,
    asset_id character varying(255) NOT NULL,
    page_number integer,
    display_order integer,
    source_locator text,
    created_at timestamp(6) without time zone NOT NULL,
    CONSTRAINT knowledge_content_version_media_pkey PRIMARY KEY (id),
    CONSTRAINT uq_kcontentver_media UNIQUE (version_id, asset_id),
    CONSTRAINT fk_kcontentver_media_version
        FOREIGN KEY (version_id) REFERENCES knowledge_content_versions(id) ON DELETE CASCADE,
    CONSTRAINT fk_kcontentver_media_asset
        FOREIGN KEY (asset_id) REFERENCES media_assets(id)
);

CREATE INDEX idx_kcontentver_media_version ON knowledge_content_version_media (version_id);
CREATE INDEX idx_kcontentver_media_asset ON knowledge_content_version_media (asset_id);
