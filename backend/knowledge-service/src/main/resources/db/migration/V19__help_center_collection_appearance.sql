-- How a folder looks as a Help Center collection: a one-line description and an icon key
-- (the web app maps the key to an icon; unknown keys fall back to a folder icon).
ALTER TABLE knowledge_folders ADD COLUMN IF NOT EXISTS description VARCHAR(200);
ALTER TABLE knowledge_folders ADD COLUMN IF NOT EXISTS icon VARCHAR(40);
