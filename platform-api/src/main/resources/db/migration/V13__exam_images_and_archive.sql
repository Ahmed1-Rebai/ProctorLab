-- An exam that has candidates' results is archived instead of deleted: it leaves the teacher's list, its results stay.
alter table exams add column archived_at timestamptz;

-- Optional pictures of questions (a diagram, a screenshot, a table). The bytes are in the object storage; a question
-- names its picture by id, and the sessions' copies of the questions keep naming it, so a picture lives as long as its exam.
create table exam_images (
    id              uuid         primary key,
    institution_id  varchar(64)  not null references institutions (id),
    exam_id         uuid         not null references exams (id) on delete cascade,
    object_key      varchar(300) not null,
    content_type    varchar(40)  not null,
    size_bytes      bigint       not null,
    created_at      timestamptz  not null
);
create index exam_images_exam_idx on exam_images (exam_id);
