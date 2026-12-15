-- Stop old relay instances first: they do not respect claims. No data is deleted.
BEGIN;
DO $$
BEGIN
    IF to_regclass('ordering.outbox') IS NOT NULL THEN
        ALTER TABLE ordering.outbox
            ADD COLUMN IF NOT EXISTS claim_token UUID,
            ADD COLUMN IF NOT EXISTS available_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            ADD COLUMN IF NOT EXISTS attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
            ADD COLUMN IF NOT EXISTS last_error TEXT;
        CREATE INDEX IF NOT EXISTS outbox_claimable
            ON ordering.outbox(available_at, created_at, event_id) WHERE published_at IS NULL;
    END IF;
END $$;
COMMIT;
