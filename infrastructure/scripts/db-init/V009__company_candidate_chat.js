// Run with mongosh after V007 and before enabling company-based chat writers.
// Supply dryRun=true for inspection. Optional verifiedApps is a trusted Application Service export.
// V009 only adds fields to existing documents. Ambiguous data requires a separate reconciliation.
(() => {
  const chat = typeof dbChat === 'undefined' ? db.getSiblingDB('searchjob_chat') : dbChat;
  const inspect = typeof dryRun !== 'undefined' && dryRun;
  const apps = typeof verifiedApps === 'undefined' ? null : verifiedApps;
  const check = (ok, reason) => { if (!ok) throw new Error(reason); };
  check(chat.getName() === 'searchjob_chat', 'Unexpected database');
  const c = chat.conversations;
  const m = chat.messages;
  const backupName = 'chat_v009_backup';
  const backup = chat.getCollection(backupName);
  const duplicate = c.aggregate([
    { $group: { _id: { company: '$companyId', candidate: '$candidateId' }, n: { $sum: 1 } } },
    { $match: { n: { $gt: 1 } } }, { $limit: 1 }
  ]).hasNext();
  check(!duplicate, 'Resolve duplicate threads before applying the unique index');
  check(!chat.chat_blocks.findOne({ companyId: { $exists: false } }), 'Resolve legacy recruiter blocks first');
  const legacy = { contexts: { $exists: false } };
  const rows = c.find(legacy).toArray();
  const plan = rows.map(row => {
    check([row.companyId, row.candidateId, row.appId, row.jobId].every(Boolean), 'Incomplete thread identity');
    check(row.status !== 'CLOSED', 'Verify closed application status before migration');
    const original = { applicationId: row.appId, jobId: row.jobId, jobTitle: row.snapshot?.jobTitle || '' };
    const contexts = [original];
    const withdrawn = [];
    if (apps) {
      const matches = apps.filter(a => a.companyId === row.companyId && a.candidateId === row.candidateId);
      check(matches.some(a => a.applicationId === row.appId && a.jobId === row.jobId), 'Application mismatch');
      for (const a of matches) {
        if (a.applicationId !== row.appId) {
          contexts.push({ applicationId: a.applicationId, jobId: a.jobId, jobTitle: a.jobTitle || '' });
        }
        if (a.status === 'withdrawn') withdrawn.push(a.applicationId);
      }
      check(withdrawn.length < contexts.length, 'Verify withdrawn thread status');
    }
    return { row, contexts, withdrawn, original };
  });
  printjson({ dryRun: inspect, legacyThreads: rows.length, messages: m.countDocuments(),
    applicationLinks: plan.reduce((total, p) => total + p.contexts.length, 0) });
  if (inspect) return;

  c.createIndex({ companyId: 1, candidateId: 1 }, { unique: true, name: 'conv_company_candidate_unique_idx' });
  c.createIndex({ companyId: 1, updatedAt: -1, _id: -1 }, { name: 'conv_company_inbox_idx' });
  c.createIndex({ 'contexts.applicationId': 1 }, { name: 'conv_context_idx' });
  chat.chat_blocks.createIndex({ candidateId: 1, companyId: 1 }, { unique: true, name: 'block_company_idx' });
  if (!plan.length) return;

  // Never keep a backup past the source document's own expiry.
  backup.createIndex({ until: 1 }, { expireAfterSeconds: 0, name: 'v009_backup_ttl' });
  const until = Date.now() + 7 * 86400000;
  const equal = (a, b) => EJSON.stringify(a) === EJSON.stringify(b);
  const session = chat.getMongo().startSession();
  try {
    const tx = session.getDatabase(chat.getName());
    function addFields(collection, original, fields) {
      const key = { _id: original._id };
      const docs = tx.getCollection(collection);
      check(equal(docs.findOne(key), original), 'Concurrent update, rerun migration');
      tx.getCollection(backupName).insertOne({
        _id: collection + ':' + original._id, collection, original,
        until: new Date(Math.min(until, original.expireAt.getTime()))
      });
      check(docs.updateOne(key, { $set: fields }).matchedCount === 1, 'Missing source document');
      const updated = docs.findOne(key);
      for (const field of Object.keys(fields)) {
        check(equal(updated[field], fields[field]), 'Context verification failed');
        delete updated[field];
      }
      check(equal(updated, original), 'Original data changed');
    }
    for (const { row, contexts, withdrawn, original } of plan) {
      session.withTransaction(() => {
        addFields('conversations', row, { contexts, withdrawn });
        tx.messages.find({ convId: row._id, context: { $exists: false } }).forEach(msg => {
          addFields('messages', msg, { context: original });
        });
      }, { readConcern: { level: 'snapshot' }, writeConcern: { w: 'majority' } });
    }
  } finally {
    session.endSession();
  }
  printjson({ verifiedBackups: backup.countDocuments(), remaining: c.countDocuments(legacy) });
})();
