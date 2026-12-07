-- Optimistic locking for stock updates (see Product.version).
alter table products add column version bigint not null default 0;
