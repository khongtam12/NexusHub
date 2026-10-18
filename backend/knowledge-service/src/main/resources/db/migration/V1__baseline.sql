--
-- PostgreSQL database dump
--

-- Dumped from database version 18.3
-- Dumped by pg_dump version 18.3

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: public; Type: SCHEMA; Schema: -; Owner: -
--

CREATE SCHEMA IF NOT EXISTS public;


--
-- Name: SCHEMA public; Type: COMMENT; Schema: -; Owner: -
--

COMMENT ON SCHEMA public IS 'standard public schema';


SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: content_gap_suggestions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.content_gap_suggestions (
    id character varying(255) NOT NULL,
    detected_at timestamp(6) without time zone,
    impact_score integer NOT NULL,
    sample_queries text NOT NULL,
    status character varying(255) NOT NULL,
    suggested_topic character varying(255) NOT NULL,
    tenant_id character varying(255) NOT NULL,
    promoted_content_id character varying(255),
    CONSTRAINT content_gap_suggestions_status_check CHECK (((status)::text = ANY ((ARRAY['NEW'::character varying, 'DISMISSED'::character varying, 'PROMOTED'::character varying])::text[])))
);


--
-- Name: content_media; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.content_media (
    id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    display_order integer,
    page_number integer,
    source_locator text,
    asset_id character varying(255) NOT NULL,
    content_id character varying(255) NOT NULL
);


--
-- Name: github_connections; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.github_connections (
    id character varying(255) NOT NULL,
    connected_at timestamp(6) without time zone NOT NULL,
    connected_by character varying(255) NOT NULL,
    github_account_login character varying(255) NOT NULL,
    installation_id character varying(255) NOT NULL,
    tenant_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone
);


--
-- Name: help_center_settings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.help_center_settings (
    id character varying(255) NOT NULL,
    logo_url character varying(500),
    primary_color character varying(7) NOT NULL,
    site_name character varying(255) NOT NULL,
    tagline character varying(255),
    tenant_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone,
    updated_by character varying(255)
);


--
-- Name: knowledge_content_versions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.knowledge_content_versions (
    id character varying(255) NOT NULL,
    body_snapshot text NOT NULL,
    created_at timestamp(6) without time zone,
    edited_by character varying(255) NOT NULL,
    status_snapshot character varying(255) NOT NULL,
    title_snapshot character varying(255) NOT NULL,
    trigger_type character varying(255),
    content_id character varying(255) NOT NULL,
    CONSTRAINT knowledge_content_versions_status_snapshot_check CHECK (((status_snapshot)::text = ANY ((ARRAY['DRAFT'::character varying, 'PUBLISHED'::character varying, 'ARCHIVED'::character varying])::text[]))),
    CONSTRAINT knowledge_content_versions_trigger_type_check CHECK (((trigger_type)::text = ANY ((ARRAY['PUBLISH'::character varying, 'EDIT'::character varying, 'RESTORE'::character varying])::text[])))
);


--
-- Name: knowledge_contents; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.knowledge_contents (
    id character varying(255) NOT NULL,
    author_id character varying(255) NOT NULL,
    authority_level character varying(255) NOT NULL,
    body text NOT NULL,
    copilot_enabled boolean NOT NULL,
    created_at timestamp(6) without time zone,
    effective_from timestamp(6) without time zone NOT NULL,
    effective_to timestamp(6) without time zone,
    external_hash character varying(64),
    external_ref character varying(255),
    fin_enabled boolean NOT NULL,
    helpcenter_enabled boolean NOT NULL,
    helpcenter_enabled_at timestamp(6) without time zone,
    helpcenter_enabled_by character varying(255),
    locale character varying(255) NOT NULL,
    owner_id character varying(255),
    pending_hash character varying(64),
    published_at timestamp(6) without time zone,
    review_status character varying(255) NOT NULL,
    source character varying(255) NOT NULL,
    source_id character varying(255),
    status character varying(255) NOT NULL,
    tenant_id character varying(255) NOT NULL,
    title character varying(255) NOT NULL,
    translation_group_id character varying(255),
    type character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone,
    visibility character varying(255) NOT NULL,
    folder_id character varying(255),
    CONSTRAINT knowledge_contents_authority_level_check CHECK (((authority_level)::text = ANY ((ARRAY['OFFICIAL_POLICY'::character varying, 'PRODUCT_DOC'::character varying, 'FAQ'::character varying, 'AGENT_TRANSCRIPT'::character varying, 'EXTERNAL_CONTRIBUTED'::character varying])::text[]))),
    CONSTRAINT knowledge_contents_review_status_check CHECK (((review_status)::text = ANY ((ARRAY['NONE'::character varying, 'PENDING_REVIEW'::character varying, 'APPROVED'::character varying])::text[]))),
    CONSTRAINT knowledge_contents_source_check CHECK (((source)::text = ANY ((ARRAY['MANUAL'::character varying, 'AGENT_ANSWER_PROMOTED'::character varying, 'IMPORT'::character varying])::text[]))),
    CONSTRAINT knowledge_contents_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'PUBLISHED'::character varying, 'ARCHIVED'::character varying])::text[]))),
    CONSTRAINT knowledge_contents_type_check CHECK (((type)::text = ANY ((ARRAY['PUBLIC_ARTICLE'::character varying, 'INTERNAL_ARTICLE'::character varying, 'SNIPPET'::character varying])::text[]))),
    CONSTRAINT knowledge_contents_visibility_check CHECK (((visibility)::text = ANY ((ARRAY['PUBLIC'::character varying, 'INTERNAL'::character varying, 'AGENT_ONLY'::character varying])::text[])))
);


--
-- Name: knowledge_folders; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.knowledge_folders (
    id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone,
    created_by character varying(255) NOT NULL,
    depth integer NOT NULL,
    name character varying(255) NOT NULL,
    sort_order integer NOT NULL,
    tenant_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone,
    parent_id character varying(255)
);


--
-- Name: knowledge_outbox_events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.knowledge_outbox_events (
    id character varying(255) NOT NULL,
    aggregate_id character varying(255) NOT NULL,
    attempts integer NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    event_type character varying(255) NOT NULL,
    last_error text,
    max_attempts integer NOT NULL,
    next_retry_at timestamp(6) without time zone,
    payload text NOT NULL,
    published_at timestamp(6) without time zone,
    status character varying(255) NOT NULL,
    tenant_id character varying(255) NOT NULL,
    CONSTRAINT knowledge_outbox_events_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'PUBLISHED'::character varying, 'FAILED'::character varying])::text[])))
);


--
-- Name: knowledge_saved_views; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.knowledge_saved_views (
    id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone,
    filter_json text NOT NULL,
    name character varying(255) NOT NULL,
    owner_id character varying(255) NOT NULL,
    is_shared boolean NOT NULL,
    tenant_id character varying(255) NOT NULL
);


--
-- Name: knowledge_sources; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.knowledge_sources (
    id character varying(255) NOT NULL,
    auto_publish boolean NOT NULL,
    auto_sync_enabled boolean NOT NULL,
    config text NOT NULL,
    connector_kind character varying(255) NOT NULL,
    content_type character varying(255) NOT NULL,
    created_at timestamp(6) without time zone,
    default_copilot_enabled boolean NOT NULL,
    default_fin_enabled boolean NOT NULL,
    last_content_id character varying(255),
    last_error character varying(255),
    last_synced_at timestamp(6) without time zone,
    name character varying(255) NOT NULL,
    next_sync_at timestamp(6) without time zone,
    sync_interval_minutes integer,
    sync_status character varying(255) NOT NULL,
    tenant_id character varying(255) NOT NULL,
    folder_id character varying(255),
    CONSTRAINT knowledge_sources_connector_kind_check CHECK (((connector_kind)::text = ANY ((ARRAY['PDF_UPLOAD'::character varying, 'WEBSITE_CRAWL'::character varying, 'GITHUB'::character varying, 'CONFLUENCE'::character varying, 'NOTION'::character varying, 'GURU'::character varying, 'ZENDESK'::character varying])::text[]))),
    CONSTRAINT knowledge_sources_content_type_check CHECK (((content_type)::text = ANY ((ARRAY['PUBLIC_ARTICLE'::character varying, 'INTERNAL_ARTICLE'::character varying, 'SNIPPET'::character varying])::text[]))),
    CONSTRAINT knowledge_sources_sync_status_check CHECK (((sync_status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'BROKEN'::character varying, 'UNVERIFIED'::character varying])::text[])))
);


--
-- Name: media_assets; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.media_assets (
    id character varying(255) NOT NULL,
    byte_size bigint NOT NULL,
    content_type character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    ocr_confidence double precision,
    ocr_error character varying(500),
    ocr_language character varying(16),
    ocr_status character varying(255) NOT NULL,
    ocr_text text,
    origin_url text,
    public_url character varying(255) NOT NULL,
    s3_key character varying(255) NOT NULL,
    sha256 character varying(64) NOT NULL,
    tenant_id character varying(255) NOT NULL,
    CONSTRAINT media_assets_ocr_status_check CHECK (((ocr_status)::text = ANY ((ARRAY['PENDING'::character varying, 'PROCESSING'::character varying, 'COMPLETED'::character varying, 'NEEDS_REVIEW'::character varying, 'FAILED'::character varying])::text[])))
);


--
-- Name: source_sync_runs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.source_sync_runs (
    id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone,
    finished_at timestamp(6) without time zone,
    images_found integer DEFAULT 0 NOT NULL,
    images_mirrored integer DEFAULT 0 NOT NULL,
    images_skipped integer DEFAULT 0 NOT NULL,
    last_error text,
    pages_changed_but_skipped integer NOT NULL,
    pages_created integer NOT NULL,
    pages_failed integer NOT NULL,
    pages_found integer NOT NULL,
    pages_missing integer NOT NULL,
    pages_skipped integer NOT NULL,
    pages_unchanged integer NOT NULL,
    pages_updated integer NOT NULL,
    started_at timestamp(6) without time zone,
    status character varying(255) NOT NULL,
    tenant_id character varying(255) NOT NULL,
    triggered_by character varying(255) NOT NULL,
    videos_skipped integer DEFAULT 0 NOT NULL,
    source_id character varying(255) NOT NULL,
    CONSTRAINT source_sync_runs_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'RUNNING'::character varying, 'SUCCEEDED'::character varying, 'PARTIAL'::character varying, 'FAILED'::character varying])::text[])))
);


--
-- Name: content_gap_suggestions content_gap_suggestions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.content_gap_suggestions
    ADD CONSTRAINT content_gap_suggestions_pkey PRIMARY KEY (id);


--
-- Name: content_media content_media_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.content_media
    ADD CONSTRAINT content_media_pkey PRIMARY KEY (id);


--
-- Name: github_connections github_connections_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.github_connections
    ADD CONSTRAINT github_connections_pkey PRIMARY KEY (id);


--
-- Name: help_center_settings help_center_settings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.help_center_settings
    ADD CONSTRAINT help_center_settings_pkey PRIMARY KEY (id);


--
-- Name: knowledge_content_versions knowledge_content_versions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.knowledge_content_versions
    ADD CONSTRAINT knowledge_content_versions_pkey PRIMARY KEY (id);


--
-- Name: knowledge_contents knowledge_contents_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.knowledge_contents
    ADD CONSTRAINT knowledge_contents_pkey PRIMARY KEY (id);


--
-- Name: knowledge_folders knowledge_folders_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.knowledge_folders
    ADD CONSTRAINT knowledge_folders_pkey PRIMARY KEY (id);


--
-- Name: knowledge_outbox_events knowledge_outbox_events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.knowledge_outbox_events
    ADD CONSTRAINT knowledge_outbox_events_pkey PRIMARY KEY (id);


--
-- Name: knowledge_saved_views knowledge_saved_views_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.knowledge_saved_views
    ADD CONSTRAINT knowledge_saved_views_pkey PRIMARY KEY (id);


--
-- Name: knowledge_sources knowledge_sources_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.knowledge_sources
    ADD CONSTRAINT knowledge_sources_pkey PRIMARY KEY (id);


--
-- Name: media_assets media_assets_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_assets
    ADD CONSTRAINT media_assets_pkey PRIMARY KEY (id);


--
-- Name: source_sync_runs source_sync_runs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.source_sync_runs
    ADD CONSTRAINT source_sync_runs_pkey PRIMARY KEY (id);


--
-- Name: github_connections uk_github_connections_tenant; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.github_connections
    ADD CONSTRAINT uk_github_connections_tenant UNIQUE (tenant_id);


--
-- Name: help_center_settings uk_helpcenter_settings_tenant; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.help_center_settings
    ADD CONSTRAINT uk_helpcenter_settings_tenant UNIQUE (tenant_id);


--
-- Name: content_media uq_content_media; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.content_media
    ADD CONSTRAINT uq_content_media UNIQUE (content_id, asset_id);


--
-- Name: media_assets uq_media_asset_tenant_sha256; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.media_assets
    ADD CONSTRAINT uq_media_asset_tenant_sha256 UNIQUE (tenant_id, sha256);


--
-- Name: idx_content_media_asset; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_content_media_asset ON public.content_media USING btree (asset_id);


--
-- Name: idx_content_media_content; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_content_media_content ON public.content_media USING btree (content_id);


--
-- Name: idx_gapsuggestion_tenant_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gapsuggestion_tenant_status ON public.content_gap_suggestions USING btree (tenant_id, status);


--
-- Name: idx_kcontent_tenant_folder; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_kcontent_tenant_folder ON public.knowledge_contents USING btree (tenant_id, folder_id);


--
-- Name: idx_kcontent_tenant_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_kcontent_tenant_status ON public.knowledge_contents USING btree (tenant_id, status);


--
-- Name: idx_kcontent_tenant_type_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_kcontent_tenant_type_status ON public.knowledge_contents USING btree (tenant_id, type, status);


--
-- Name: idx_kcontentver_content; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_kcontentver_content ON public.knowledge_content_versions USING btree (content_id);


--
-- Name: idx_kfolder_tenant_parent; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_kfolder_tenant_parent ON public.knowledge_folders USING btree (tenant_id, parent_id);


--
-- Name: idx_koutbox_aggregate_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_koutbox_aggregate_id ON public.knowledge_outbox_events USING btree (aggregate_id);


--
-- Name: idx_koutbox_status_retry; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_koutbox_status_retry ON public.knowledge_outbox_events USING btree (status, next_retry_at, created_at);


--
-- Name: idx_ksavedview_tenant_owner; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ksavedview_tenant_owner ON public.knowledge_saved_views USING btree (tenant_id, owner_id);


--
-- Name: idx_ksource_next_sync; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ksource_next_sync ON public.knowledge_sources USING btree (next_sync_at);


--
-- Name: idx_ksource_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ksource_tenant ON public.knowledge_sources USING btree (tenant_id);


--
-- Name: idx_syncrun_source_started; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_syncrun_source_started ON public.source_sync_runs USING btree (source_id, started_at DESC);


--
-- Name: idx_syncrun_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_syncrun_tenant ON public.source_sync_runs USING btree (tenant_id);


--
-- PostgreSQL database dump complete
--

