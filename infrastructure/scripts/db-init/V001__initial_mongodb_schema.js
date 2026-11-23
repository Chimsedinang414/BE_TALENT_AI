// ============================================
// Search Job Platform — MongoDB Initialization
// ============================================
// This script creates databases and service users for MongoDB.
// Run manually or via docker-entrypoint-initdb.d for Mongo.
//
// IMPORTANT: In production, use a secret manager for passwords.

const migrationName = 'V001__initial_mongodb_schema';
const migrationLedger = db.getSiblingDB('searchjob_migrations').getCollection('schema_migrations');

if (!process.env.PROFILE_DB_PASSWORD || !process.env.NTF_DB_PASSWORD) {
  throw new Error('PROFILE_DB_PASSWORD and NTF_DB_PASSWORD must be set for MongoDB initialization');
}

function ensureCollection(database, name, options) {
  const exists = database.getCollectionInfos({ name }).length > 0;
  if (!exists) {
    database.createCollection(name, options || {});
  } else if (options && options.validator) {
    database.runCommand({ collMod: name, validator: options.validator });
  }
}

if (migrationLedger.findOne({ _id: migrationName })) {
  print(`MongoDB migration ${migrationName} already applied`);
  quit(0);
}

// ---- Profile Service ----
db = db.getSiblingDB('searchjob_profiles');

if (!db.getUser('svc_profile')) {
  db.createUser({
    user: 'svc_profile',
    pwd: process.env.PROFILE_DB_PASSWORD,
    roles: [
      { role: 'readWrite', db: 'searchjob_profiles' }
    ]
  });
}

// Create initial collections with validators
ensureCollection(db, 'profiles', {
  validator: {
    $jsonSchema: {
      bsonType: 'object',
      required: ['user_id', 'created_at'],
      properties: {
        user_id: { bsonType: 'string', description: 'Reference to auth service user ID' },
        full_name: { bsonType: 'string' },
        email: { bsonType: 'string' },
        phone: { bsonType: 'string' },
        headline: { bsonType: 'string' },
        summary: { bsonType: 'string' },
        skills: { bsonType: 'array', items: { bsonType: 'string' } },
        privacy: {
          bsonType: 'object',
          properties: {
            is_searchable: { bsonType: 'bool' },
            show_email: { bsonType: 'bool' },
            show_phone: { bsonType: 'bool' }
          }
        },
        created_at: { bsonType: 'date' },
        updated_at: { bsonType: 'date' }
      }
    }
  }
});

db.profiles.createIndex({ user_id: 1 }, { unique: true });
db.profiles.createIndex({ 'skills': 1 });
db.profiles.createIndex({ 'privacy.is_searchable': 1 });

ensureCollection(db, 'resumes');
db.resumes.createIndex({ user_id: 1 });

ensureCollection(db, 'educations');
db.educations.createIndex({ user_id: 1 });

ensureCollection(db, 'experiences');
db.experiences.createIndex({ user_id: 1 });

// Outbox for reliable event publishing
ensureCollection(db, 'outbox');
db.outbox.createIndex({ published_at: 1 }, { partialFilterExpression: { published_at: null } });

print(' searchjob_profiles initialized');

// ---- Notification Service ----
db = db.getSiblingDB('searchjob_notifications');

if (!db.getUser('svc_notification')) {
  db.createUser({
    user: 'svc_notification',
    pwd: process.env.NTF_DB_PASSWORD,
    roles: [
      { role: 'readWrite', db: 'searchjob_notifications' }
    ]
  });
}

ensureCollection(db, 'notifications', {
  validator: {
    $jsonSchema: {
      bsonType: 'object',
      required: ['recipient_id', 'type', 'channel', 'status', 'created_at'],
      properties: {
        recipient_id: { bsonType: 'string' },
        type: { enum: ['application_submitted', 'application_status_changed', 'interview_invited', 'interview_updated', 'interview_cancelled', 'interview_result', 'job_recommended', 'recruiter_new_application', 'application_withdrawn', 'interview_response', 'company_verification', 'job_moderated', 'payment_completed', 'payment_failed', 'subscription_expiring', 'subscription_expired', 'auth_otp_requested', 'password_changed', 'account_locked', 'report_update', 'system'] },
        channel: { enum: ['email', 'in_app', 'in_app_and_email'] },
        status: { enum: ['pending', 'sent', 'failed', 'read'] },
        subject: { bsonType: 'string' },
        body: { bsonType: 'string' },
        metadata: { bsonType: 'object' },
        retry_count: { bsonType: 'int' },
        sent_at: { bsonType: 'date' },
        read_at: { bsonType: 'date' },
        created_at: { bsonType: 'date' }
      }
    }
  }
});

db.notifications.createIndex({ recipient_id: 1, created_at: -1 });
db.notifications.createIndex({ recipient_id: 1, 'metadata.eventId': 1 }, {
  unique: true,
  partialFilterExpression: { 'metadata.eventId': { $type: 'string' } }
});
db.notifications.createIndex({ status: 1 }, { partialFilterExpression: { status: 'pending' } });

ensureCollection(db, 'notification_templates');
db.notification_templates.createIndex({ type: 1, channel: 1 }, { unique: true });

print(' searchjob_notifications initialized');
migrationLedger.insertOne({ _id: migrationName, appliedAt: new Date() });
