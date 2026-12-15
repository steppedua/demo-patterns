-- One-time upgrade for an existing demo/test database. Safe to rerun; never truncates data.
-- Run with psql -v ON_ERROR_STOP=1, while the application and integration tests are stopped.
BEGIN;
DO $$
BEGIN
    -- A fresh database will get the new definition from schema.sql at application startup.
    IF to_regclass('ordering.outbox') IS NOT NULL THEN
        ALTER TABLE ordering.outbox ADD COLUMN IF NOT EXISTS payload TEXT;
        -- The legacy stand emitted exactly this v1 contract from these two stored identifiers.
        UPDATE ordering.outbox
        SET payload = json_build_object(
            'eventId', event_id, 'orderId', order_id, 'schemaVersion', 1
        )::text
        WHERE payload IS NULL;
        ALTER TABLE ordering.outbox ALTER COLUMN payload SET NOT NULL;
    END IF;
END $$;
COMMIT;
