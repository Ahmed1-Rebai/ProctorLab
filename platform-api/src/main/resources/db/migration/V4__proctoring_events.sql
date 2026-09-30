-- Week 5: the Secure Client reports what happens during the exam, in signed batches.

-- One row per monitored attempt. Each time a Secure Client starts monitoring, the epoch goes up and
-- a new signing key applies (the key is derived from the epoch, never stored).
create table attempt_monitors (
    attempt_id      uuid         primary key references attempts (id) on delete cascade,
    institution_id  varchar(64)  not null references institutions (id),
    epoch           integer      not null,               -- 0: the client never started monitoring
    last_seq        bigint       not null default 0,     -- sequence number of the last batch received
    last_seen_at    timestamptz  not null,               -- last batch (every batch is also a heartbeat)
    missed_since    timestamptz                          -- set when the heartbeat stopped, until it returns
);
create index attempt_monitors_silent_idx on attempt_monitors (last_seen_at) where missed_since is null;

create table proctoring_events (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    attempt_id      uuid         not null references attempts (id) on delete cascade,
    type            varchar(40)  not null,
    severity        varchar(10)  not null check (severity in ('INFO', 'LOW', 'MEDIUM', 'HIGH')),
    source          varchar(10)  not null check (source in ('CLIENT', 'SERVER')),
    occurred_at     timestamptz  not null,               -- the client's clock for client events
    received_at     timestamptz  not null,               -- the server's clock
    batch_seq       bigint,                              -- the batch it came in (client events)
    data            jsonb        not null default '{}'
);
create index proctoring_events_attempt_idx on proctoring_events (attempt_id, occurred_at);
