-- Week 3: exam sessions take a snapshot of the exam; candidates sit attempts and save answers.

-- The exam as it was when the session was scheduled: later edits never change a running exam.
alter table exam_sessions add column exam_snapshot jsonb       not null default '{}';
alter table exam_sessions add column created_by    varchar(64) references users (id);

create table attempts (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    session_id      uuid         not null references exam_sessions (id),
    candidate_id    varchar(64)  not null references users (id),
    status          varchar(20)  not null check (status in ('IN_PROGRESS', 'SUBMITTED')),
    started_at      timestamptz  not null,
    deadline        timestamptz  not null,              -- set by the server clock, never by the client
    submitted_at    timestamptz,
    auto_submitted  boolean      not null default false, -- true when the deadline submitted it
    score           numeric(8,2),
    max_score       numeric(8,2) not null,
    version         bigint       not null default 0,
    unique (session_id, candidate_id)
);
create index attempts_session_idx on attempts (session_id);

create table answers (
    attempt_id      uuid         not null references attempts (id) on delete cascade,
    item_id         uuid         not null,
    institution_id  varchar(64)  not null references institutions (id),
    selected        jsonb        not null,               -- ids of the chosen options, e.g. ["b"]
    points_awarded  numeric(6,2),
    updated_at      timestamptz  not null,
    primary key (attempt_id, item_id)
);
