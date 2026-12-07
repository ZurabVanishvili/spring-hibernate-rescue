// Rewrites the results table in README.md (between the results markers) from bench/out/*.json,
// so README numbers always equal bench/results.md. Commit links point at the merge commit of each fix branch.
import { readFileSync, writeFileSync } from 'node:fs';
import { execSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { METRICS, loadAll } from './report.mjs';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const repoUrl = 'https://github.com/ZurabVanishvili/spring-hibernate-rescue';
const results = loadAll();
const before = results['v0-broken'];

const merges = execSync('git log --merges --format="%H %s" main', { cwd: root, encoding: 'utf8' })
  .trim().split('\n').filter(Boolean)
  .map((line) => ({ sha: line.slice(0, 40), subject: line.slice(41) }));
const mergeOf = (branch) => merges.find((m) => m.subject.includes(`'${branch}'`));

const rows = [
  { d: 'D1 N+1 selects', branch: 'fix/01-n-plus-one', stage: 'after-01',
    symptom: 'GET /orders runs one query per customer, order\'s lines and product on the page',
    cause: 'Lazy associations walked one entity at a time while mapping DTOs',
    fix: 'Page ids, then one query with an entity graph (customer, lines, lines.product)',
    metrics: ['listStatements'] },
  { d: 'D2 Open Session In View', branch: 'fix/02-open-in-view', stage: 'after-02',
    symptom: 'With open-in-view=false, GET /orders/{id} fails with LazyInitializationException (HTTP 500)',
    cause: 'Entities left the transaction; the controller lazy-loaded them only because OSIV kept the session open',
    fix: 'open-in-view=false, DTO mapping inside the service transaction, explicit entity-graph fetch plan',
    metrics: ['openInView', 'detailStatements'] },
  { d: 'D3 Lost update', branch: 'fix/03-lost-update', stage: 'after-03',
    symptom: 'Concurrent orders all succeed but stock drops by less than the units sold',
    cause: 'Read-modify-write of Product.stock without any locking',
    fix: '@Version optimistic locking, bounded retry (5 attempts), then 409 ProblemDetail',
    metrics: ['lostUpdates', 'ordersCreated'] },
  { d: 'D4 In-memory paging', branch: 'fix/04-db-paging', stage: 'after-04',
    symptom: 'GET /orders slow and allocation-heavy; cost grows with table size, not page size',
    cause: 'findAll() of every order, then sort and subList in Java',
    fix: 'Pageable ids query + count query in PostgreSQL, whitelisted sort, (column, id) indexes (Flyway V3)',
    metrics: ['listP50', 'listP95', 'listAlloc'] },
  { d: 'D5 No JDBC batching', branch: 'fix/05-batch-inserts', stage: 'after-05',
    symptom: 'POST /products/bulk sends one INSERT round trip per row despite batch_size=50',
    cause: 'IDENTITY ids force Hibernate to execute each INSERT immediately, which disables batching',
    fix: 'Pooled SEQUENCE (allocationSize 50, Flyway V4), batch_size 50, order_inserts',
    metrics: ['bulkMillis', 'bulkInserts', 'bulkBatches'] },
];

const lines = [
  '| Defect | Symptom | Root cause | Fix | Before → after (bench/results.md) | Commit |',
  '|---|---|---|---|---|---|',
];
for (const r of rows) {
  const after = results[r.stage];
  const merge = mergeOf(r.branch);
  const values = r.metrics.map((id) => {
    const [label, get] = METRICS[id];
    return `${label}: ${get(before)} → ${after ? get(after) : `[PLACEHOLDER: run bench/run.sh ${r.stage}]`}`;
  }).join('<br>');
  const link = merge ? `[${merge.sha.slice(0, 7)}](${repoUrl}/commit/${merge.sha})` : '[PLACEHOLDER: merge commit]';
  lines.push(`| ${r.d} | ${r.symptom} | ${r.cause} | ${r.fix} | ${values} | ${link} |`);
}

const readmePath = join(root, 'README.md');
const readme = readFileSync(readmePath, 'utf8');
const start = '<!-- results:start -->';
const end = '<!-- results:end -->';
const i = readme.indexOf(start);
const j = readme.indexOf(end);
if (i < 0 || j < 0) throw new Error('README.md has no results markers');
writeFileSync(readmePath, readme.slice(0, i + start.length) + '\n' + lines.join('\n') + '\n' + readme.slice(j));
console.log('updated README.md results table');
