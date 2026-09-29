-- ProctorLab initial schema: tenancy, users, exams and sessions.
-- Every tenant-owned table carries institution_id; Hibernate filters on it automatically (@TenantId).

create table institutions (
    id          varchar(64)  primary key,          -- slug of the Keycloak group, e.g. 'demo-university'
    name        varchar(200) not null,
    created_at  timestamptz  not null default now()
);

create table users (
    id              varchar(64)  primary key,       -- Keycloak subject (sub claim)
    institution_id  varchar(64)  not null references institutions (id),
    username        varchar(100) not null,
    display_name    varchar(200),
    email           varchar(254),
    created_at      timestamptz  not null default now()
);
create index users_institution_idx on users (institution_id);

create table exams (
    id                uuid         primary key,
    institution_id    varchar(64)  not null references institutions (id),
    title             varchar(200) not null,
    description       text,
    duration_minutes  integer      not null check (duration_minutes between 1 and 600),
    security_level    varchar(20)  not null check (security_level in ('BROWSER', 'SECURE_CLIENT')),
    proctoring_config jsonb        not null default '{}',
    created_by        varchar(64)  not null references users (id),
    created_at        timestamptz  not null,
    updated_at        timestamptz  not null,
    version           bigint       not null default 0
);
create index exams_institution_idx on exams (institution_id);

create table exam_items (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    exam_id         uuid         not null references exams (id) on delete cascade,
    position        integer      not null,
    points          numeric(6,2) not null check (points >= 0),
    content         jsonb        not null,            -- e.g. {"type":"MCQ","prompt":…,"options":[…]}
    created_at      timestamptz  not null,
    updated_at      timestamptz  not null
);
create index exam_items_exam_idx on exam_items (exam_id, position);

create table exam_sessions (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    exam_id         uuid         not null references exams (id) on delete cascade,
    title           varchar(200) not null,
    starts_at       timestamptz  not null,
    ends_at         timestamptz  not null,
    access_code     varchar(32)  unique,
    created_at      timestamptz  not null,
    check (ends_at > starts_at)
);
create index exam_sessions_institution_idx on exam_sessions (institution_id);

create table session_candidates (
    session_id      uuid         not null references exam_sessions (id) on delete cascade,
    institution_id  varchar(64)  not null references institutions (id),
    email           varchar(254) not null,
    user_id         varchar(64)  references users (id),
    invited_at      timestamptz  not null,
    primary key (session_id, email)
);
