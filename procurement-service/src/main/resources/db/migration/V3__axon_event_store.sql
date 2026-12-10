-- Axon JPA event store and processor infrastructure.
--
-- This schema is used only for local / non-Docker runs where the Axon Server
-- connector is disabled (AXON_SERVER_ENABLED=false). The table and column names
-- below match the DDL that Hibernate 7 generates for Axon 4.13.2 under Spring
-- Boot's CamelCaseToUnderscoresNamingStrategy, so `spring.jpa.hibernate.ddl-auto=validate`
-- succeeds. In Docker Compose AXON_SERVER_ENABLED=true and Axon Server stores the
-- events instead, so these tables remain empty but harmless.

CREATE TABLE IF NOT EXISTS domain_event_entry (
    global_index BIGINT NOT NULL,
    sequence_number BIGINT NOT NULL,
    aggregate_identifier VARCHAR(255) NOT NULL,
    event_identifier VARCHAR(255) NOT NULL,
    payload_revision VARCHAR(255) DEFAULT NULL,
    payload_type VARCHAR(255) NOT NULL,
    time_stamp VARCHAR(255) NOT NULL,
    type VARCHAR(255) DEFAULT NULL,
    meta_data BLOB,
    payload BLOB NOT NULL,
    PRIMARY KEY (global_index),
    UNIQUE KEY IDX8s1f994p4la2ipb13me2xqm1w (aggregate_identifier, sequence_number),
    UNIQUE KEY UKfwe6lsa8bfo6hyas6ud3m8c7x (event_identifier)
);

-- Hibernate's table generator for DomainEventEntry.globalIndex (GenerationType.AUTO).
CREATE TABLE IF NOT EXISTS domain_event_entry_seq (
    next_val BIGINT DEFAULT NULL
);
INSERT INTO domain_event_entry_seq (next_val) VALUES (1);

CREATE TABLE IF NOT EXISTS snapshot_event_entry (
    sequence_number BIGINT NOT NULL,
    aggregate_identifier VARCHAR(255) NOT NULL,
    event_identifier VARCHAR(255) NOT NULL,
    payload_revision VARCHAR(255) DEFAULT NULL,
    payload_type VARCHAR(255) NOT NULL,
    time_stamp VARCHAR(255) NOT NULL,
    type VARCHAR(255) NOT NULL,
    meta_data BLOB,
    payload BLOB NOT NULL,
    PRIMARY KEY (sequence_number, aggregate_identifier, type),
    UNIQUE KEY UKe1uucjseo68gopmnd0vgdl44h (event_identifier)
);

CREATE TABLE IF NOT EXISTS token_entry (
    segment INT NOT NULL,
    owner VARCHAR(255) DEFAULT NULL,
    processor_name VARCHAR(255) NOT NULL,
    timestamp VARCHAR(255) NOT NULL,
    token_type VARCHAR(255) DEFAULT NULL,
    token BLOB,
    PRIMARY KEY (segment, processor_name)
);

-- Hibernate's table generator for AssociationValueEntry.id (GenerationType.AUTO).
CREATE TABLE IF NOT EXISTS association_value_entry_seq (
    next_val BIGINT DEFAULT NULL
);
INSERT INTO association_value_entry_seq (next_val) VALUES (1);

CREATE TABLE IF NOT EXISTS saga_entry (
    revision VARCHAR(255) DEFAULT NULL,
    saga_id VARCHAR(255) NOT NULL,
    saga_type VARCHAR(255) DEFAULT NULL,
    serialized_saga BLOB,
    PRIMARY KEY (saga_id)
);

CREATE TABLE IF NOT EXISTS association_value_entry (
    id BIGINT NOT NULL,
    association_key VARCHAR(255) NOT NULL,
    association_value VARCHAR(255) DEFAULT NULL,
    saga_id VARCHAR(255) NOT NULL,
    saga_type VARCHAR(255) DEFAULT NULL,
    PRIMARY KEY (id),
    KEY IDXk45eqnxkgd8hpdn6xixn8sgft (saga_type, association_key, association_value),
    KEY IDXgv5k1v2mh6frxuy5c0hgbau94 (saga_id, saga_type)
);

CREATE TABLE IF NOT EXISTS dead_letter_entry (
    enqueued_at DATETIME(6) NOT NULL,
    last_touched DATETIME(6) DEFAULT NULL,
    processing_started DATETIME(6) DEFAULT NULL,
    sequence_index BIGINT NOT NULL,
    sequence_number BIGINT DEFAULT NULL,
    cause_message VARCHAR(1023) DEFAULT NULL,
    aggregate_identifier VARCHAR(255) DEFAULT NULL,
    cause_type VARCHAR(255) DEFAULT NULL,
    dead_letter_id VARCHAR(255) NOT NULL,
    event_identifier VARCHAR(255) NOT NULL,
    message_type VARCHAR(255) NOT NULL,
    payload_revision VARCHAR(255) DEFAULT NULL,
    payload_type VARCHAR(255) NOT NULL,
    processing_group VARCHAR(255) NOT NULL,
    sequence_identifier VARCHAR(255) NOT NULL,
    time_stamp VARCHAR(255) NOT NULL,
    token_type VARCHAR(255) DEFAULT NULL,
    type VARCHAR(255) DEFAULT NULL,
    diagnostics BLOB,
    meta_data BLOB,
    payload BLOB NOT NULL,
    token BLOB,
    PRIMARY KEY (dead_letter_id),
    UNIQUE KEY IDXhlr8io86j74qy298xf720n16v (processing_group, sequence_identifier, sequence_index),
    KEY IDXe67wcx5fiq9hl4y4qkhlcj9cg (processing_group),
    KEY IDXrwucpgs6sn93ldgoeh2q9k6bn (processing_group, sequence_identifier)
);
