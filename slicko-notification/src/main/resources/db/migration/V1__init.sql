-- notification_db - baseline schema for slicko-notification (derived from PDF s18). Expand/contract migrations only; never edit an applied file.
CREATE TABLE notification_templates (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  code VARCHAR(60) NOT NULL, channel VARCHAR(10) NOT NULL, locale VARCHAR(10) NOT NULL DEFAULT 'en',
  version INT NOT NULL DEFAULT 1,
  subject TEXT, body TEXT NOT NULL,
  active BOOLEAN NOT NULL DEFAULT true, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_template UNIQUE (code, channel, locale, version)
);
CREATE TABLE notification_logs (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  event_id UUID NOT NULL,
  user_id UUID, channel VARCHAR(10) NOT NULL,
  recipient_masked VARCHAR(120),
  template_code VARCHAR(60) NOT NULL, template_version INT,
  status VARCHAR(10) NOT NULL,                   -- QUEUED, SENT, FAILED, SKIPPED
  provider_message_id VARCHAR(100), attempts INT NOT NULL DEFAULT 0, error VARCHAR(300),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_notification_dedupe UNIQUE (event_id, channel, template_code)
);
CREATE TABLE notification_preferences (
  user_id UUID NOT NULL, channel VARCHAR(10) NOT NULL, category VARCHAR(30) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT true,         -- transactional messages cannot be disabled
  PRIMARY KEY (user_id, channel, category)
);
