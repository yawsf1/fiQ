-- How many questions the AI model answered today for one person, under a pseudonym. Forgotten after two days. The questions are not stored.
create table ai_allowance (
    who  text not null,
    day  date not null,
    used int  not null,
    primary key (who, day)
);

-- Answers given per day, to know how many needed a paid model.
create table answer_count (
    day  date not null,
    kind text not null check (kind in ('CHECK', 'QUESTION')),
    n    int  not null,
    primary key (day, kind)
);
