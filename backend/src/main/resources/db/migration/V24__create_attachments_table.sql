-- User-uploaded evidence for the multimodal agents: chart screenshots, filing PDFs and broker
-- holdings screenshots. Raw bytes are kept only briefly (a scheduled purge nulls `content`);
-- the extracted text and metadata stay so past runs remain explainable.
CREATE TABLE attachments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind VARCHAR(30) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    original_filename VARCHAR(255),
    size_bytes BIGINT NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    page_count INTEGER,
    content BYTEA,
    extracted_text TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    content_purged_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_attachments_user_id ON attachments(user_id);
CREATE INDEX idx_attachments_created_at ON attachments(created_at);

-- Re-uploading the same file returns the existing row instead of storing it twice.
CREATE UNIQUE INDEX idx_attachments_user_sha256 ON attachments(user_id, sha256);
