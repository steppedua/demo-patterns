CREATE SCHEMA IF NOT EXISTS ordering;
CREATE SCHEMA IF NOT EXISTS shipping;
CREATE TABLE IF NOT EXISTS ordering.orders (
  id UUID PRIMARY KEY, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS ordering.outbox (
  event_id UUID PRIMARY KEY, order_id UUID NOT NULL REFERENCES ordering.orders(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), published_at TIMESTAMPTZ,
  payload TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS outbox_pending ON ordering.outbox(created_at) WHERE published_at IS NULL;
CREATE TABLE IF NOT EXISTS ordering.shedlock (
  name VARCHAR(64) PRIMARY KEY, lock_until TIMESTAMP(3) NOT NULL,
  locked_at TIMESTAMP(3) NOT NULL, locked_by VARCHAR(255) NOT NULL
);
CREATE TABLE IF NOT EXISTS shipping.inbox (
  event_id UUID PRIMARY KEY, received_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS shipping.shipments (
  order_id UUID PRIMARY KEY, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
