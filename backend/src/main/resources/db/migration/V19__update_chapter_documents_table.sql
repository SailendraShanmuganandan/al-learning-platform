-- V19: Update chapter_documents table for source document management (SRS 3.19)
ALTER TABLE chapter_documents RENAME COLUMN file_name TO original_file_name;
ALTER TABLE chapter_documents RENAME COLUMN file_type TO content_type;
ALTER TABLE chapter_documents RENAME COLUMN file_size_bytes TO size_bytes;

ALTER TABLE chapter_documents ADD COLUMN IF NOT EXISTS display_name VARCHAR(255);
UPDATE chapter_documents SET display_name = original_file_name WHERE display_name IS NULL;
ALTER TABLE chapter_documents ALTER COLUMN display_name SET NOT NULL;

ALTER TABLE chapter_documents ADD COLUMN IF NOT EXISTS extraction_message TEXT;

CREATE INDEX IF NOT EXISTS idx_chapter_documents_chapter_status
    ON chapter_documents (chapter_id, status);

CREATE INDEX IF NOT EXISTS idx_chapter_documents_chatbot
    ON chapter_documents (chapter_id, is_chatbot_source)
    WHERE status = 'ACTIVE' AND extraction_status = 'EXTRACTED';
