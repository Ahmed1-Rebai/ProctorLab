-- Week 9: teachers' coding environments, built into images by the Runner Node.

-- Spring Modulith's event publication registry (the outbox): an event is stored in the transaction
-- that raises it, then delivered (e.g. to RabbitMQ) after the commit, and retried if that failed.
create table event_publication (
    id                      uuid         primary key,
    listener_id             text         not null,
    event_type              text         not null,
    serialized_event        text         not null,
    publication_date        timestamptz  not null,
    completion_date         timestamptz,
    status                  text,
    completion_attempts     int,
    last_resubmission_date  timestamptz
);
create index event_publication_serialized_event_hash_idx on event_publication using hash (serialized_event);
create index event_publication_by_completion_date_idx on event_publication (completion_date);

create table environments (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    name            varchar(200) not null,
    template        varchar(20)  not null check (template in ('JAVA_MAVEN', 'PYTHON', 'NODE', 'CPP')),
    files           jsonb        not null default '{}',   -- the teacher's versions of the template's editable files
    created_by      varchar(64)  references users (id),
    created_at      timestamptz  not null,
    updated_at      timestamptz  not null,
    version         bigint       not null default 0
);
create index environments_institution_idx on environments (institution_id);

create table environment_builds (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    environment_id  uuid         not null references environments (id) on delete cascade,
    number          integer      not null,
    status          varchar(20)  not null check (status in ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    image           varchar(300),                          -- registry/repository:tag, once built
    digest          varchar(300),
    checks          jsonb        not null default '[]',
    error           text,
    log             text         not null default '',
    requested_by    varchar(64)  references users (id),
    requested_at    timestamptz  not null,
    finished_at     timestamptz,
    unique (environment_id, number)
);
