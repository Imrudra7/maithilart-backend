-- Neon / Cloud PostgreSQL Idempotent Schema Bootstrap
-- Safe for non-superuser managed roles (e.g., neondb_owner on neondb)
CREATE SCHEMA IF NOT EXISTS auth;
CREATE SCHEMA IF NOT EXISTS users;
CREATE SCHEMA IF NOT EXISTS product;
CREATE SCHEMA IF NOT EXISTS pagebuilder;
CREATE SCHEMA IF NOT EXISTS communicator;
CREATE SCHEMA IF NOT EXISTS cart;
CREATE SCHEMA IF NOT EXISTS orders;
CREATE SCHEMA IF NOT EXISTS payment;
CREATE SCHEMA IF NOT EXISTS inventory;
CREATE SCHEMA IF NOT EXISTS notification;
CREATE SCHEMA IF NOT EXISTS batch;
CREATE SCHEMA IF NOT EXISTS batch_schema;

CREATE TABLE IF NOT EXISTS communicator.event (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100),
    entity_id VARCHAR(100),
    payload JSONB NOT NULL,
    metadata JSONB,
    payload_version INTEGER NOT NULL DEFAULT 1,
    idempotency_key VARCHAR(150) UNIQUE,
    publisher VARCHAR(100) NOT NULL,
    correlation_id UUID,
    status VARCHAR(30) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS communicator.subscription (
    subscription_id UUID PRIMARY KEY,
    subscriber_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_communicator_subscription UNIQUE (subscriber_name, event_type)
);

CREATE TABLE IF NOT EXISTS communicator.delivery (
    delivery_id UUID PRIMARY KEY,
    event_id UUID NOT NULL REFERENCES communicator.event(event_id) ON DELETE CASCADE,
    subscription_id UUID NOT NULL REFERENCES communicator.subscription(subscription_id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_retry INTEGER NOT NULL DEFAULT 5,
    next_retry_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    last_attempted_at TIMESTAMP WITH TIME ZONE,
    processed_at TIMESTAMP WITH TIME ZONE,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_communicator_delivery UNIQUE (event_id, subscription_id)
);

CREATE INDEX IF NOT EXISTS idx_communicator_event_status_created ON communicator.event (status, created_at);
CREATE INDEX IF NOT EXISTS idx_communicator_delivery_poll ON communicator.delivery (status, next_retry_at, created_at);
