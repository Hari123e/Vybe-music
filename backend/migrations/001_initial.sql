-- VYBE PostgreSQL Production Schema Migration (001_initial.sql)
-- Audio binaries are NEVER stored in PostgreSQL; store object keys referencing S3-compatible storage + CDN.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE roles (
  id SMALLSERIAL PRIMARY KEY,
  code VARCHAR(32) UNIQUE NOT NULL CHECK (code IN ('SUPER_ADMIN', 'ADMIN', 'USER')),
  description TEXT NOT NULL
);

INSERT INTO roles (code, description) VALUES
  ('SUPER_ADMIN', 'Full platform owner privileges'),
  ('ADMIN', 'Catalogue, upload, rights, and moderation administrator'),
  ('USER', 'Standard ad-free listener')
ON CONFLICT (code) DO NOTHING;

CREATE TABLE users (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  auth_uid VARCHAR(128) UNIQUE NOT NULL,
  email VARCHAR(256) UNIQUE,
  display_name VARCHAR(120) NOT NULL,
  avatar_object_key TEXT,
  role_id SMALLINT NOT NULL REFERENCES roles(id),
  preferred_quality VARCHAR(32) NOT NULL DEFAULT 'HIGH',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE artists (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  name VARCHAR(200) NOT NULL,
  bio TEXT,
  image_object_key TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE albums (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  artist_id UUID NOT NULL REFERENCES artists(id) ON DELETE RESTRICT,
  title VARCHAR(200) NOT NULL,
  release_date DATE,
  genre VARCHAR(80),
  artwork_object_key TEXT,
  published BOOLEAN NOT NULL DEFAULT FALSE,
  featured BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE genres (
  id SERIAL PRIMARY KEY,
  name VARCHAR(80) UNIQUE NOT NULL
);

CREATE TABLE tracks (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  artist_id UUID NOT NULL REFERENCES artists(id) ON DELETE RESTRICT,
  album_id UUID REFERENCES albums(id) ON DELETE SET NULL,
  genre_id INT REFERENCES genres(id) ON DELETE SET NULL,
  title VARCHAR(200) NOT NULL,
  language VARCHAR(60) NOT NULL DEFAULT 'Instrumental',
  description TEXT,
  release_date DATE,
  duration_ms INT NOT NULL DEFAULT 0,
  source_format VARCHAR(24) NOT NULL,
  codec VARCHAR(32) NOT NULL,
  bitrate_kbps INT,
  sample_rate_hz INT,
  bit_depth SMALLINT,
  original_object_key TEXT NOT NULL,
  stream_manifest_key TEXT,
  artwork_object_key TEXT,
  lyrics TEXT,
  published BOOLEAN NOT NULL DEFAULT FALSE,
  featured BOOLEAN NOT NULL DEFAULT FALSE,
  trending BOOLEAN NOT NULL DEFAULT FALSE,
  downloadable BOOLEAN NOT NULL DEFAULT TRUE,
  play_count BIGINT NOT NULL DEFAULT 0,
  uploaded_by UUID REFERENCES users(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tracks_published ON tracks (published, created_at DESC);
CREATE INDEX idx_tracks_search ON tracks USING GIN (to_tsvector('english', title || ' ' || COALESCE(description, '')));

CREATE TABLE music_licenses (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  track_id UUID NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
  license_type VARCHAR(120) NOT NULL,
  rights_holder VARCHAR(200) NOT NULL,
  territory VARCHAR(80) NOT NULL DEFAULT 'WORLDWIDE',
  status VARCHAR(32) NOT NULL DEFAULT 'VERIFIED',
  expires_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE playlists (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  title VARCHAR(120) NOT NULL,
  description TEXT,
  mood VARCHAR(60),
  shared_publicly BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE playlist_tracks (
  playlist_id UUID NOT NULL REFERENCES playlists(id) ON DELETE CASCADE,
  track_id UUID NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
  position INT NOT NULL,
  added_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (playlist_id, track_id)
);

CREATE TABLE liked_tracks (
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track_id UUID NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, track_id)
);

CREATE TABLE listening_history (
  id BIGSERIAL PRIMARY KEY,
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track_id UUID NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
  played_duration_ms INT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_history_user_time ON listening_history (user_id, created_at DESC);

CREATE TABLE downloads (
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track_id UUID NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
  quality_tier VARCHAR(32) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (user_id, track_id)
);

CREATE TABLE upload_jobs (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  created_by UUID NOT NULL REFERENCES users(id),
  file_name VARCHAR(300) NOT NULL,
  mime_type VARCHAR(120),
  size_bytes BIGINT,
  object_key TEXT,
  status VARCHAR(32) NOT NULL DEFAULT 'VALIDATING',
  progress_percent SMALLINT NOT NULL DEFAULT 0,
  error_message TEXT,
  track_id UUID REFERENCES tracks(id) ON DELETE SET NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE processing_jobs (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  upload_job_id UUID NOT NULL REFERENCES upload_jobs(id) ON DELETE CASCADE,
  stage VARCHAR(64) NOT NULL,
  output_variant VARCHAR(64),
  preserve_lossless BOOLEAN NOT NULL DEFAULT TRUE,
  status VARCHAR(32) NOT NULL,
  log_detail TEXT,
  started_at TIMESTAMPTZ,
  finished_at TIMESTAMPTZ
);

CREATE TABLE user_devices (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  device_name VARCHAR(120) NOT NULL,
  platform VARCHAR(32) NOT NULL,
  last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE audit_logs (
  id BIGSERIAL PRIMARY KEY,
  actor_id UUID REFERENCES users(id),
  action VARCHAR(120) NOT NULL,
  target_type VARCHAR(60) NOT NULL,
  target_id VARCHAR(128),
  details TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_audit_created ON audit_logs (created_at DESC);
