-- fiQ's library of known scams: written by fiQ from published descriptions, not reported by anyone. Never counted on the radar.
create table known_scam (
    id        bigint generated always as identity primary key,
    edition   text not null,
    family    text not null,
    category  text not null,
    language  text not null,
    text      text not null,
    embedding public.vector(384) not null
);
create index known_scam_embedding on known_scam using hnsw (embedding public.vector_cosine_ops);
