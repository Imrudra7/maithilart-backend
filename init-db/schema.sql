-- MaithilArt PostgreSQL Schema Bootstrap (Local Dev - default user: auth_user)
-- For custom production DB/user credentials, use: init-db/prod-bootstrap.psql

-- 1. Create all microservice schemas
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

-- 2. Ownership
ALTER SCHEMA auth OWNER TO auth_user;
ALTER SCHEMA users OWNER TO auth_user;
ALTER SCHEMA product OWNER TO auth_user;
ALTER SCHEMA pagebuilder OWNER TO auth_user;
ALTER SCHEMA communicator OWNER TO auth_user;
ALTER SCHEMA cart OWNER TO auth_user;
ALTER SCHEMA orders OWNER TO auth_user;
ALTER SCHEMA payment OWNER TO auth_user;
ALTER SCHEMA inventory OWNER TO auth_user;
ALTER SCHEMA notification OWNER TO auth_user;
ALTER SCHEMA batch OWNER TO auth_user;
ALTER SCHEMA batch_schema OWNER TO auth_user;

-- 3. Schema grants
GRANT USAGE, CREATE ON SCHEMA auth TO auth_user;
GRANT USAGE, CREATE ON SCHEMA users TO auth_user;
GRANT USAGE, CREATE ON SCHEMA product TO auth_user;
GRANT USAGE, CREATE ON SCHEMA pagebuilder TO auth_user;
GRANT USAGE, CREATE ON SCHEMA communicator TO auth_user;
GRANT USAGE, CREATE ON SCHEMA cart TO auth_user;
GRANT USAGE, CREATE ON SCHEMA orders TO auth_user;
GRANT USAGE, CREATE ON SCHEMA payment TO auth_user;
GRANT USAGE, CREATE ON SCHEMA inventory TO auth_user;
GRANT USAGE, CREATE ON SCHEMA notification TO auth_user;
GRANT USAGE, CREATE ON SCHEMA batch TO auth_user;
GRANT USAGE, CREATE ON SCHEMA batch_schema TO auth_user;

-- 4. Default privileges for Hibernate auto-DDL tables & sequences
ALTER DEFAULT PRIVILEGES IN SCHEMA auth GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA auth GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA users GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA users GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA product GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA product GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA pagebuilder GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA pagebuilder GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA communicator GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA communicator GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA cart GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA cart GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA orders GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA orders GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA payment GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA payment GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA inventory GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA inventory GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA notification GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA notification GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA batch GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA batch GRANT ALL ON SEQUENCES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA batch_schema GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA batch_schema GRANT ALL ON SEQUENCES TO auth_user;

-- 5. Search path across schemas
ALTER USER auth_user SET search_path TO users, auth, product, pagebuilder, communicator, cart, orders, payment, inventory, notification, batch_schema, batch, public;

-- 6. Pre-create Communicator Outbox / EventBus tables so pollers never race on first startup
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

ALTER TABLE communicator.event OWNER TO auth_user;
ALTER TABLE communicator.subscription OWNER TO auth_user;
ALTER TABLE communicator.delivery OWNER TO auth_user;

-- 7. Grants on any pre-existing tables/sequences
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA auth TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA users TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA product TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA pagebuilder TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA communicator TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA cart TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA orders TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA payment TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA inventory TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA notification TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA batch TO auth_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA batch_schema TO auth_user;

GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA auth TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA users TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA product TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA pagebuilder TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA communicator TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA cart TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA orders TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA payment TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA inventory TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA notification TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA batch TO auth_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA batch_schema TO auth_user;
