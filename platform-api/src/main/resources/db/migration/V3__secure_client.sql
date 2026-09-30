-- Week 4: the Secure Client launches from a single-use ticket and starts attempts after a system check.

create table launch_tickets (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    session_id      uuid         not null references exam_sessions (id) on delete cascade,
    user_id         varchar(64)  not null references users (id),
    token_hash      varchar(64)  not null unique,  -- SHA-256 of the ticket; the ticket itself is never stored
    claims          jsonb        not null,         -- identity copied into the client token (name, email, roles)
    expires_at      timestamptz  not null,
    used_at         timestamptz,
    created_at      timestamptz  not null
);
create index launch_tickets_expires_idx on launch_tickets (expires_at);

-- Which program ran the attempt, and what the Secure Client's system check found.
alter table attempts add column client      varchar(20) not null default 'BROWSER'
    check (client in ('BROWSER', 'SECURE_CLIENT'));
alter table attempts add column device_info jsonb;
