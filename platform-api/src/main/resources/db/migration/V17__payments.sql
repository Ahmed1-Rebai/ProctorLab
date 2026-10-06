-- Payments of exam sessions (pay per session, before it opens), and their invoices. A payment keeps what it paid for (the
-- session's quote, the seats) even if the session is changed or deleted later. Card numbers are never stored: only the
-- brand and the last four digits.
create sequence invoice_number_seq;

create table payments (
    id                  uuid           primary key,
    institution_id      varchar(64)    not null references institutions (id),
    session_id          uuid           not null,
    session_title       varchar(200)   not null,
    exam_title          varchar(200)   not null,
    seats               integer        not null,
    quote               jsonb          not null,
    previously_paid     numeric(12, 3) not null default 0,
    amount              numeric(12, 3) not null,
    vat                 numeric(12, 3) not null,
    total               numeric(12, 3) not null,
    currency            varchar(3)     not null,
    status              varchar(20)    not null
        check (status in ('PENDING', 'REQUIRES_ACTION', 'SUCCEEDED', 'FAILED', 'CANCELED')),
    provider            varchar(20)    not null,
    provider_reference  varchar(80),
    card_brand          varchar(20),
    card_last4          varchar(4),
    failure_reason      varchar(300),
    created_by          varchar(64)    not null,
    created_at          timestamptz    not null,
    paid_at             timestamptz,
    invoice_number      varchar(20)    unique
);
create index payments_session_idx on payments (session_id);
create index payments_institution_idx on payments (institution_id, created_at);
