-- Week 8: proctors review each flag, send messages and warnings, and may end an attempt.

-- A proctor confirms or dismisses each flag; dismissed flags no longer count in the risk score.
alter table proctoring_events add column review_status varchar(20) not null default 'PENDING'
    check (review_status in ('PENDING', 'CONFIRMED', 'DISMISSED'));
alter table proctoring_events add column reviewed_by varchar(64) references users (id);
alter table proctoring_events add column reviewed_at timestamptz;
alter table proctoring_events add column review_note varchar(500);

-- Messages from proctors to candidates, kept so the Secure Client gets those it missed.
create table proctor_messages (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    attempt_id      uuid         not null references attempts (id) on delete cascade,
    kind            varchar(20)  not null check (kind in ('MESSAGE', 'WARNING', 'TERMINATED')),
    text            varchar(1000) not null,
    sent_by         varchar(64)  not null references users (id),
    sent_at         timestamptz  not null
);
create index proctor_messages_attempt_idx on proctor_messages (attempt_id, sent_at);

-- What staff did, and when: check-in decisions, flag reviews, warnings, ended attempts.
create table audit_log (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    actor_id        varchar(64)  not null references users (id),
    action          varchar(40)  not null,
    target_type     varchar(20)  not null,
    target_id       uuid         not null,
    details         jsonb        not null default '{}',
    at              timestamptz  not null
);
create index audit_log_target_idx on audit_log (target_id, at);

-- An attempt ended by a proctor keeps its answers and score, marked as ended.
alter table attempts add column ended_by varchar(64) references users (id);
