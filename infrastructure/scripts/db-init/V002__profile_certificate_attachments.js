const migrationName = 'V002__profile_certificate_attachments';
const ledger = db.getSiblingDB('searchjob_migrations').getCollection('schema_migrations');

if (ledger.findOne({ _id: migrationName })) {
  print(`MongoDB migration ${migrationName} already applied`);
  quit(0);
}

const profileDb = db.getSiblingDB('searchjob_profiles');
if (profileDb.getCollectionInfos({ name: 'certificates' }).length === 0) {
  profileDb.createCollection('certificates');
}
profileDb.certificates.createIndex({ user_id: 1 });
ledger.insertOne({ _id: migrationName, appliedAt: new Date() });
print(`MongoDB migration ${migrationName} applied`);
