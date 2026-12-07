-- Indexes for the sortable GET /orders columns. The id suffix matches the tie-breaker the service appends,
-- so ORDER BY <column>, id ... OFFSET/FETCH can be served by an index scan instead of a full sort.
create index idx_orders_created_at_id on orders (created_at, id);
create index idx_orders_total_id on orders (total, id);
