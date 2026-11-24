/** One-off, resumable demo company refresh. Run from BE_TALENT_AI with Node 20+. */
import { readFileSync, writeFileSync, existsSync, mkdirSync } from 'node:fs';
import { join, resolve, dirname } from 'node:path';
import { randomUUID, createHash } from 'node:crypto';
import { spawnSync } from 'node:child_process';

const root = resolve(import.meta.dirname, '../..');
const source = process.env.TOPCV_SOURCE_DIR || 'C:/Users/Admin/Downloads/topcv_500_companies';
const planPath = join(import.meta.dirname, '.demo-companies-plan.json');
const assetPath = join(import.meta.dirname, '.demo-companies-assets.json');
const backupDir = join(import.meta.dirname, '.demo-companies-backup');
const excluded = new Set(['1932', '169712', '32586', '94167', '252491', '144708', '118962']);
const primary = new Map([
  ['04a2e966-5fe9-49bd-8acd-7df65d9b8028', '2419'], // active technology jobs -> FPT Telecom
  ['fa100000-0000-4000-8000-000000000001', '198518'], // technology jobs -> Viettel
  ['fa100000-0000-4000-8000-000000000002', '16716'], // mixed jobs -> Techcombank
  ['ebd7614e-10c8-434e-a6fd-c1b51eec65fb', '126954'], // software job -> ITECHWX
  ['fa100000-0000-4000-8000-000000000003', '493'], // reserved verified profile -> VPBank
]);

function db(database, sql) {
  const result = spawnSync('docker', ['exec', '-i', 'searchjob-postgres', 'psql', '-X', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres', '-d', database, '-At', '-f', '-'], { input: sql, encoding: 'utf8', maxBuffer: 10 * 1024 * 1024 });
  if (result.error || result.status !== 0) throw new Error(`Database command failed: ${result.error?.message || result.stderr}`);
  return result.stdout.trim();
}
function quote(value) {
  if (value == null) return 'NULL';
  return `'${String(value).replaceAll("'", "''")}'`;
}
function intOrNull(value) { return Number.isInteger(value) ? String(value) : 'NULL'; }
function envFile() {
  const values = {};
  for (const line of readFileSync(join(root, '.env'), 'utf8').split(/\r?\n/)) {
    const m = line.match(/^([A-Z][A-Z0-9_]*)=(.*)$/);
    if (m) values[m[1]] = m[2].replace(/^['"]|['"]$/g, '');
  }
  return values;
}
function selectedCompanies() {
  const items = JSON.parse(readFileSync(join(source, 'companies.json'), 'utf8'));
  const found = items.map(x => ({ ...x, sourceId: /^images\/(\d+)-/.exec(x.logoUrl || '')?.[1], coverId: /^images\/(\d+)-/.exec(x.coverImageUrl || '')?.[1] }))
    .filter(x => x.sourceId && x.sourceId === x.coverId && !excluded.has(x.sourceId));
  if (found.length !== 50 || new Set(found.map(x => x.name.toLocaleLowerCase('vi'))).size !== 50) throw new Error('Expected exactly 50 distinct company profiles');
  for (const x of found) {
    for (const relative of [x.logoUrl, x.coverImageUrl]) {
      const file = resolve(source, relative);
      if (!file.startsWith(resolve(source) + '\\') || !existsSync(file)) throw new Error(`Missing image: ${relative}`);
    }
    if (!x.name?.trim() || x.name.length > 255 || !x.taxCode?.trim()) throw new Error(`Invalid source profile ${x.sourceId}`);
  }
  return found;
}
function roster() {
  const lines = db('searchjob_company', "SELECT row_to_json(t)::text FROM (SELECT id,company_name,user_id,verification_status FROM company.companies ORDER BY id) t");
  return lines ? lines.split(/\r?\n/).map(JSON.parse) : [];
}
function fingerprint(rows) { return createHash('sha256').update(JSON.stringify(rows)).digest('hex'); }
function makePlan() {
  const selected = selectedCompanies();
  const old = roster();
  if (old.length !== 46) throw new Error(`Expected 46 existing companies, found ${old.length}`);
  const bySource = new Map(selected.map(x => [x.sourceId, x]));
  const assignments = [];
  const used = new Set();
  for (const row of old) {
    const sourceId = primary.get(row.id);
    if (!sourceId) continue;
    if (!bySource.has(sourceId)) throw new Error(`Missing priority source ${sourceId}`);
    assignments.push({ companyId: row.id, userId: row.user_id, oldName: row.company_name, verificationStatus: row.verification_status, sourceId, isNew: false });
    used.add(sourceId);
  }
  const remaining = selected.filter(x => !used.has(x.sourceId));
  for (const row of old.filter(x => !primary.has(x.id))) {
    const profile = remaining.shift();
    assignments.push({ companyId: row.id, userId: row.user_id, oldName: row.company_name, verificationStatus: row.verification_status, sourceId: profile.sourceId, isNew: false });
  }
  for (const profile of remaining) {
    assignments.push({ companyId: randomUUID(), userId: randomUUID(), oldName: null, verificationStatus: 'UNVERIFIED', sourceId: profile.sourceId, isNew: true });
  }
  if (assignments.length !== 50 || assignments.filter(x => x.isNew).length !== 4) throw new Error('Unexpected company assignment count');
  const plan = { createdAt: new Date().toISOString(), source, oldFingerprint: fingerprint(old), assignments: assignments.map(a => ({ ...a, profile: bySource.get(a.sourceId) })) };
  writeFileSync(planPath, JSON.stringify(plan, null, 2) + '\n');
  const lines = ['# Demo company plan', '', '50 source profiles with company-specific logo and cover. Existing company IDs and recruiter user IDs remain attached to their accounts. Four public demo profiles are new.', '', '| Old profile | New profile | Source ID | Existing jobs |', '| --- | --- | --- | --- |'];
  const counts = db('searchjob_jobs', 'SELECT company_id::text || \'|\' || count(*)::text FROM jobs.job_posts GROUP BY company_id');
  const jobCounts = new Map(counts.split(/\r?\n/).filter(Boolean).map(line => { const [id, count] = line.split('|'); return [id, +count]; }));
  for (const a of plan.assignments) lines.push(`| ${a.oldName || '(new)'} | ${a.profile.name.replaceAll('|', '\\|')} | ${a.sourceId} | ${jobCounts.get(a.companyId) || 0} |`);
  lines.push('', 'Seven jobs with two test-only company IDs will be reassigned to the FPT Telecom company ID. All other job/company IDs are preserved. Verification status is preserved; no company is newly marked verified.', '');
  writeFileSync(join(import.meta.dirname, '.demo-companies-plan.md'), lines.join('\n'));
  console.log(`Prepared ${plan.assignments.length} companies (${plan.assignments.filter(x => x.isNew).length} new). Preview: ${join(import.meta.dirname, '.demo-companies-plan.md')}`);
}

async function upload(file, publicId, config) {
  const form = new FormData();
  form.set('file', new Blob([readFileSync(file)], { type: 'image/webp' }), 'image.webp');
  form.set('public_id', publicId);
  form.set('overwrite', 'true');
  const auth = Buffer.from(`${config.CLOUDINARY_API_KEY}:${config.CLOUDINARY_API_SECRET}`).toString('base64');
  const response = await fetch(`https://api.cloudinary.com/v1_1/${encodeURIComponent(config.CLOUDINARY_CLOUD_NAME)}/image/upload`, { method: 'POST', headers: { Authorization: `Basic ${auth}` }, body: form });
  const body = await response.json();
  if (!response.ok || !body.secure_url?.startsWith('https://') || body.public_id !== publicId) throw new Error(`Cloudinary upload failed for ${publicId}: HTTP ${response.status} ${body.error?.message || ''}`);
  return { url: body.secure_url, publicId: body.public_id };
}
function backup() {
  mkdirSync(backupDir, { recursive: true });
  for (const [database, table] of [['searchjob_company', 'company.companies'], ['searchjob_jobs', 'jobs.job_posts']]) {
    const result = spawnSync('docker', ['exec', 'searchjob-postgres', 'pg_dump', '-U', 'postgres', '-d', database, '--data-only', '--column-inserts', '-t', table], { encoding: 'utf8', maxBuffer: 30 * 1024 * 1024 });
    if (result.error || result.status !== 0) throw new Error(`Backup failed: ${result.error?.message || result.stderr}`);
    writeFileSync(join(backupDir, `${database}-${table.replace('.', '-')}.sql`), result.stdout);
  }
}
function companySql(plan, assets) {
  const rows = plan.assignments;
  const statements = ['BEGIN;', 'SET LOCAL lock_timeout = \'10s\';'];
  for (const a of rows.filter(x => !x.isNew)) statements.push(`UPDATE company.companies SET tax_code=${quote(`TEMP-DEMO-${a.companyId}`)} WHERE id=${quote(a.companyId)}::uuid;`);
  for (const a of rows) {
    const p = a.profile;
    const logo = assets[`${a.sourceId}:logo`], cover = assets[`${a.sourceId}:cover`];
    if (!logo || !cover) throw new Error(`Assets missing for ${a.sourceId}`);
    const desc = p.description?.trim() || `Hồ sơ demo của ${p.name}.`;
    const values = [quote(p.name), quote(desc), quote(p.taxCode), quote(p.website), intOrNull(p.companySize), intOrNull(p.foundedYear), quote(p.address), quote(logo.url), quote(logo.publicId), quote(cover.url), quote(cover.publicId)];
    if (a.isNew) {
      statements.push(`INSERT INTO company.companies(id,user_id,company_name,description,tax_code,website,company_size,founded_year,address,logo_url,logo_public_id,cover_image_url,cover_image_public_id,verification_status,version) VALUES (${quote(a.companyId)}::uuid,${quote(a.userId)}::uuid,${values.join(',')},'UNVERIFIED',0);`);
    } else {
      const cols = ['company_name','description','tax_code','website','company_size','founded_year','address','logo_url','logo_public_id','cover_image_url','cover_image_public_id'];
      statements.push(`UPDATE company.companies SET ${cols.map((c,i)=>`${c}=${values[i]}`).join(',')},contact_email=NULL,contact_phone=NULL,location_id=NULL,industry_id=NULL,version=version+1,updated_at=now() WHERE id=${quote(a.companyId)}::uuid;`);
    }
  }
  statements.push('COMMIT;');
  return statements.join('\n');
}
function check() {
  if (!existsSync(planPath)) throw new Error('Run plan mode first');
  const plan = JSON.parse(readFileSync(planPath, 'utf8'));
  if (fingerprint(roster()) !== plan.oldFingerprint) throw new Error('Company roster changed since plan');
  const fakeAssets = Object.fromEntries(plan.assignments.flatMap(a => ['logo','cover'].map(type => [`${a.sourceId}:${type}`, { url: `https://example.invalid/${a.sourceId}/${type}.webp`, publicId: `searchjob/demo-topcv/${a.sourceId}/${type}` }])));
  db('searchjob_company', companySql(plan, fakeAssets).replace(/COMMIT;\s*$/, 'ROLLBACK;'));
  const fpt = plan.assignments.find(x => x.sourceId === '2419');
  db('searchjob_jobs', `BEGIN; UPDATE jobs.job_posts SET company_id=${quote(fpt.companyId)}::uuid,created_by=${quote(fpt.userId)}::uuid,updated_at=now(),version=version+1 WHERE company_id IN ('a1000000-0000-0000-0000-000000000001'::uuid,'90000000-0000-0000-0000-000000000001'::uuid); ROLLBACK;`);
  console.log('Database preflight passed; both transactions were rolled back.');
}
async function apply() {
  if (!existsSync(planPath)) throw new Error('Run plan mode first');
  const plan = JSON.parse(readFileSync(planPath, 'utf8'));
  const old = roster();
  if (fingerprint(old) !== plan.oldFingerprint) throw new Error('Company roster changed since plan; regenerate the plan');
  const expected = new Set(selectedCompanies().map(x => x.sourceId));
  if (plan.assignments.some(x => !expected.has(x.sourceId)) || expected.size !== plan.assignments.length) throw new Error('Source selection changed');
  check();
  backup();
  const config = envFile();
  for (const key of ['CLOUDINARY_API_KEY','CLOUDINARY_API_SECRET','CLOUDINARY_CLOUD_NAME']) if (!config[key]) throw new Error(`Missing ${key}`);
  const assets = existsSync(assetPath) ? JSON.parse(readFileSync(assetPath, 'utf8')) : {};
  const prefix = (config.CLOUDINARY_FOLDER_PREFIX || 'searchjob').replace(/\/$/, '');
  for (const a of plan.assignments) {
    for (const type of ['logo', 'cover']) {
      const key = `${a.sourceId}:${type}`;
      if (assets[key]) continue;
      const path = resolve(source, a.profile[type === 'logo' ? 'logoUrl' : 'coverImageUrl']);
      assets[key] = await upload(path, `${prefix}/demo-topcv/${a.sourceId}/${type}`, config);
      writeFileSync(assetPath, JSON.stringify(assets, null, 2) + '\n');
    }
    console.log(`Uploaded images for ${a.profile.name}`);
  }
  db('searchjob_company', companySql(plan, assets));
  const fpt = plan.assignments.find(x => x.sourceId === '2419');
  db('searchjob_jobs', `BEGIN; UPDATE jobs.job_posts SET company_id=${quote(fpt.companyId)}::uuid,created_by=${quote(fpt.userId)}::uuid,updated_at=now(),version=version+1 WHERE company_id IN ('a1000000-0000-0000-0000-000000000001'::uuid,'90000000-0000-0000-0000-000000000001'::uuid); COMMIT;`);
  console.log('Demo company refresh applied. Verify both databases and Cloudinary URLs.');
}

if (process.argv.includes('--apply')) await apply(); else if (process.argv.includes('--check')) check(); else makePlan();
