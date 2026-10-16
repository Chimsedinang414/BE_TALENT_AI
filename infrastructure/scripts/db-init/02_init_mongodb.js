// ============================================
// Search Job Platform — MongoDB Initialization
// ============================================
// This script creates databases and service users for MongoDB.
// Run manually or via docker-entrypoint-initdb.d for Mongo.
//
// IMPORTANT: In production, use a secret manager for passwords.

// ---- Profile Service ----
db = db.getSiblingDB('searchjob_profiles');

db.createUser({
  user: 'svc_profile',
  pwd: 'profile_dev_password',
  roles: [
    { role: 'readWrite', db: 'searchjob_profiles' }
  ]
});

// Create initial collections with validators
db.createCollection('profiles', {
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

db.createCollection('resumes');
db.resumes.createIndex({ user_id: 1 });

db.createCollection('educations');
db.educations.createIndex({ user_id: 1 });

db.createCollection('experiences');
db.experiences.createIndex({ user_id: 1 });

// Outbox for reliable event publishing
db.createCollection('outbox');
db.outbox.createIndex({ published_at: 1 }, { partialFilterExpression: { published_at: null } });

print('✅ searchjob_profiles initialized');

// ---- Notification Service ----
db = db.getSiblingDB('searchjob_notifications');

db.createUser({
  user: 'svc_notification',
  pwd: 'notification_dev_password',
  roles: [
    { role: 'readWrite', db: 'searchjob_notifications' }
  ]
});

db.createCollection('notifications', {
  validator: {
    $jsonSchema: {
      bsonType: 'object',
      required: ['recipient_id', 'type', 'channel', 'status', 'created_at'],
      properties: {
        recipient_id: { bsonType: 'string' },
        type: { enum: ['application_created', 'application_status_changed', 'job_recommendation', 'payment_completed', 'system'] },
        channel: { enum: ['email', 'in_app', 'push'] },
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
db.notifications.createIndex({ status: 1 }, { partialFilterExpression: { status: 'pending' } });

db.createCollection('notification_templates');
db.notification_templates.createIndex({ type: 1, channel: 1 }, { unique: true });

print('✅ searchjob_notifications initialized');
