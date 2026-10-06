-- Certificates for candidates who pass. Each exam may have a template: a background (none: the built-in design, or an
-- uploaded PNG, JPG or PDF page) and the fields drawn on it (text with {{placeholders}}, a QR code), as JSON.
create table certificate_templates (
    exam_id            uuid          primary key references exams (id) on delete cascade,
    institution_id     varchar(64)   not null references institutions (id),
    background_key     varchar(300),
    background_type    varchar(40)   check (background_type in ('image/png', 'image/jpeg', 'application/pdf')),
    -- The page in points (1/72 inch): A4 landscape for the built-in design, the uploaded page's or image's proportions otherwise.
    page_width         real          not null,
    page_height        real          not null,
    fields             jsonb         not null,
    updated_at         timestamptz   not null
);

-- An issued certificate: what it says is kept as it was issued (later edits of the exam, the template or the account do
-- not change it), and its PDF is rendered once and stored.
create table certificates (
    id                 uuid          primary key,
    code               varchar(32)   not null unique,
    institution_id     varchar(64)   not null references institutions (id),
    attempt_id         uuid          not null unique references attempts (id) on delete cascade,
    exam_id            uuid          not null,
    candidate_id       varchar(64)   not null,
    candidate_name     varchar(200)  not null,
    exam_title         varchar(200)  not null,
    score              numeric(8, 2) not null,
    max_score          numeric(8, 2) not null,
    percent            numeric(5, 2) not null,
    passing_score      integer       not null,
    issued_at          timestamptz   not null,
    pdf_key            varchar(300)  not null,
    values_json        jsonb         not null
);
create index certificates_candidate_idx on certificates (candidate_id);
create index certificates_exam_idx on certificates (exam_id);
