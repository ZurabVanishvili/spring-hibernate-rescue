// Renders docs/cover.png (1600x1200) and docs/before-after.png from bench/out/*.json via Playwright.
// Usage: cd docs/cover && npm install && npx playwright install chromium && node render.mjs
import { chromium } from 'playwright';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const read = (label) => JSON.parse(readFileSync(join(root, 'bench', 'out', `${label}.json`), 'utf8'));
const base = read('v0-broken');
const stage = Object.fromEntries(['after-01', 'after-02', 'after-03', 'after-04', 'after-05'].map((l) => [l, read(l)]));
const n = (v) => Number(v).toLocaleString('en-US');

const rows = [
  { id: 'D1', title: 'N+1 selects on GET /orders', fix: 'Page ids, then one entity-graph fetch',
    metric: 'SQL statements per request', before: base.listOrders.statementsPerRequest,
    after: stage['after-01'].listOrders.statementsPerRequest, unit: '' },
  { id: 'D2', title: 'Open Session In View hid lazy loading', fix: 'OSIV off, explicit fetch plan, DTOs in the service',
    metric: 'SQL statements per GET /orders/{id}', before: base.orderDetails.statementsPerRequest,
    after: stage['after-02'].orderDetails.statementsPerRequest, unit: '' },
  { id: 'D3', title: 'Lost update on concurrent stock decrement', fix: '@Version optimistic locking + bounded retry, 409',
    metric: 'Lost updates in 200 concurrent orders', before: base.concurrentOrders.medianRun.lostUpdates,
    after: stage['after-03'].concurrentOrders.medianRun.lostUpdates, unit: '' },
  { id: 'D4', title: 'In-memory paging and sorting', fix: 'Pageable + count query + sort indexes',
    metric: 'GET /orders p95 latency', before: base.listOrders.medianRun.p95Ms,
    after: stage['after-04'].listOrders.medianRun.p95Ms, unit: ' ms' },
  { id: 'D5', title: 'IDENTITY ids disabled JDBC batching', fix: 'Pooled sequence + batch_size 50 + order_inserts',
    metric: 'Bulk import of 50,000 products', before: base.bulkInsert.medianRun.millis,
    after: stage['after-05'].bulkInsert.medianRun.millis, unit: ' ms' },
];

const style = `
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { font-family: "Segoe UI", "Inter", "Helvetica Neue", Arial, sans-serif; color: #e8ecf1; background: #0f1720; }
  .before { color: #f08a7e; } .after { color: #6fd3a0; }
`;

const coverHtml = `<!doctype html><html><head><meta charset="utf-8"><style>${style}
  .page { width: 1600px; height: 1200px; padding: 80px 90px; display: flex; flex-direction: column; }
  h1 { font-size: 64px; line-height: 1.1; font-weight: 700; letter-spacing: -1px; }
  .sub { margin-top: 18px; font-size: 26px; color: #9fb0c2; }
  .rows { margin-top: 56px; display: flex; flex-direction: column; gap: 18px; flex: 1; }
  .row { display: grid; grid-template-columns: 90px 1fr 470px; align-items: center; background: #17222e;
         border: 1px solid #243344; border-radius: 14px; padding: 22px 30px; }
  .id { font-size: 34px; font-weight: 700; color: #7fb4ff; }
  .t { font-size: 29px; font-weight: 600; }
  .f { font-size: 21px; color: #9fb0c2; margin-top: 6px; }
  .m { font-size: 19px; color: #9fb0c2; text-align: right; }
  .v { font-size: 36px; font-weight: 700; text-align: right; margin-top: 4px; white-space: nowrap; }
  .arrow { color: #66788c; margin: 0 10px; }
  .foot { margin-top: 34px; font-size: 21px; color: #8193a6; display: flex; justify-content: space-between; }
</style></head><body><div class="page">
  <h1>5 production Hibernate defects,<br>fixed and measured</h1>
  <div class="sub">Spring Boot 3.5 · Hibernate 6 · PostgreSQL 16 · Testcontainers — each fix proven by a regression test</div>
  <div class="rows">
    ${rows.map((r) => `<div class="row"><div class="id">${r.id}</div>
      <div><div class="t">${r.title}</div><div class="f">${r.fix}</div></div>
      <div><div class="m">${r.metric}</div><div class="v"><span class="before">${n(r.before)}${r.unit}</span><span class="arrow">→</span><span class="after">${n(r.after)}${r.unit}</span></div></div>
    </div>`).join('')}
  </div>
  <div class="foot"><span>Measured with bench/run.sh on ${n(base.seed.orders)} synthetic orders (median of 3 runs)</span><span>github.com/ZurabVanishvili/spring-hibernate-rescue</span></div>
</div></body></html>`;

const chartHtml = `<!doctype html><html><head><meta charset="utf-8"><style>${style}
  .page { width: 1600px; padding: 60px 80px 50px; }
  h2 { font-size: 40px; font-weight: 700; }
  .sub { margin-top: 10px; font-size: 22px; color: #9fb0c2; }
  .legend { margin-top: 18px; font-size: 20px; color: #9fb0c2; display: flex; gap: 28px; }
  .sw { display: inline-block; width: 16px; height: 16px; border-radius: 3px; margin-right: 8px; vertical-align: -2px; }
  .panel { margin-top: 34px; }
  .label { font-size: 23px; font-weight: 600; margin-bottom: 10px; }
  .label span { color: #9fb0c2; font-weight: 400; }
  .bar { display: flex; align-items: center; gap: 14px; margin: 6px 0; }
  .fill { height: 30px; border-radius: 4px; min-width: 3px; }
  .val { font-size: 21px; white-space: nowrap; }
  .note { margin-top: 36px; font-size: 18px; color: #8193a6; }
</style></head><body><div class="page">
  <h2>Before → after, per defect</h2>
  <div class="sub">Bars are scaled per panel (the before value is the full width). Lower is better in every panel.</div>
  <div class="legend"><span><span class="sw" style="background:#f08a7e"></span>v0-broken</span><span><span class="sw" style="background:#6fd3a0"></span>after the fix was merged</span></div>
  ${rows.map((r) => {
    const max = Math.max(r.before, r.after, 1e-9);
    const w = (v) => Math.max(0.3, (v / max) * 1100);
    return `<div class="panel"><div class="label">${r.id} · ${r.metric} <span>— ${r.title}</span></div>
      <div class="bar"><div class="fill" style="width:${w(r.before)}px;background:#f08a7e"></div><div class="val before">${n(r.before)}${r.unit}</div></div>
      <div class="bar"><div class="fill" style="width:${w(r.after)}px;background:#6fd3a0"></div><div class="val after">${n(r.after)}${r.unit}</div></div></div>`;
  }).join('')}
  <div class="note">Source: bench/out/*.json, written by bench/run.sh (${n(base.seed.orders)} seeded orders, PostgreSQL 16 Testcontainer). Machine and method: bench/results.md.</div>
</div></body></html>`;

const browser = await chromium.launch();
try {
  const page = await browser.newPage({ viewport: { width: 1600, height: 1200 }, deviceScaleFactor: 1 });
  await page.setContent(coverHtml, { waitUntil: 'load' });
  await page.screenshot({ path: join(root, 'docs', 'cover.png'), clip: { x: 0, y: 0, width: 1600, height: 1200 } });

  await page.setContent(chartHtml, { waitUntil: 'load' });
  const height = await page.evaluate(() => document.querySelector('.page').getBoundingClientRect().height);
  await page.setViewportSize({ width: 1600, height: Math.ceil(height) });
  await page.screenshot({ path: join(root, 'docs', 'before-after.png'), fullPage: true });
  console.log('wrote docs/cover.png and docs/before-after.png');
} finally {
  await browser.close();
}
