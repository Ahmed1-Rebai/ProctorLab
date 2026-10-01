-- Week 11: automatic grading of coding tasks with the teacher's hidden tests.

-- The points a coding task earned (null until it was graded); they are part of the attempt's score.
alter table attempts add column coding_points numeric(8,2);

-- One grading: the hidden tests run against a candidate's final workspace (ATTEMPT), or against the
-- teacher's reference solution before the exam (REFERENCE). A rejudge adds a new row; the newest counts.
create table gradings (
    id              uuid         primary key,
    seq             bigint       generated always as identity,                     -- the order they were asked for
    institution_id  varchar(64)  not null references institutions (id),
    kind            varchar(10)  not null check (kind in ('ATTEMPT', 'REFERENCE')),
    exam_id         uuid         references exams (id) on delete cascade,          -- REFERENCE only
    item_id         uuid         not null,                                         -- the coding task, in the exam or its snapshot
    attempt_id      uuid         references attempts (id) on delete cascade,       -- ATTEMPT only
    fingerprint     varchar(64)  not null,                                         -- image + hidden tests + solution, as graded
    archive_key     varchar(300),                                                  -- the workspace archive that was graded
    status          varchar(10)  not null check (status in ('QUEUED', 'GRADED', 'ERROR')),
    passed          integer,
    total           integer,
    points          numeric(8,2),
    max_points      numeric(8,2),
    error           text,
    log             text         not null default '',
    queued_at       timestamptz  not null,
    finished_at     timestamptz,
    requested_by    varchar(64)  references users (id)
);
create index gradings_attempt_idx on gradings (attempt_id, seq desc);
create index gradings_item_idx on gradings (item_id, kind, seq desc);
create index gradings_open_idx on gradings (status) where status = 'QUEUED';

create table grading_results (
    grading_id      uuid         not null references gradings (id) on delete cascade,
    position        integer      not null,
    name            text         not null,
    suite           text,
    status          varchar(10)  not null check (status in ('PASSED', 'FAILED', 'ERROR', 'SKIPPED')),
    message         text,
    seconds         numeric(10,3),
    primary key (grading_id, position)
);
