-- Products get ids from a pooled sequence (allocationSize 50 in Product) instead of IDENTITY,
-- so Hibernate can batch INSERTs. INCREMENT BY must equal the JPA allocationSize.
alter table products alter column id drop identity if exists;
create sequence product_seq increment by 50;
select setval('product_seq', (select coalesce(max(id), 0) + 1 from products));
