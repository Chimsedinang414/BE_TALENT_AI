// =============================================================================
// TalentAI Platform — MongoDB Atlas Initialization Script
// =============================================================================
// Mục đích: Khởi tạo collections và index trên MongoDB Atlas.
//
// Cách chạy:
//   mongosh "mongodb+srv://<username>:<password>@<cluster>.mongodb.net" init_cloud_mongo.js
// hoặc mở MongoDB Compass kết nối tới Atlas, mở tab Mongosh và dán code này vào.
// =============================================================================

// 1. Profile Service Database
const profileDb = db.getSiblingDB('searchjob_profiles');

print('Initializing collections & indexes for searchjob_profiles...');

// Profiles Collection
if (profileDb.getCollectionInfos({ name: 'profiles' }).length === 0) {
  profileDb.createCollection('profiles');
}
profileDb.profiles.createIndex({ user_id: 1 }, { unique: true });
profileDb.profiles.createIndex({ 'skills': 1 });
profileDb.profiles.createIndex({ 'privacy.is_searchable': 1 });

// Resumes Collection
if (profileDb.getCollectionInfos({ name: 'resumes' }).length === 0) {
  profileDb.createCollection('resumes');
}
profileDb.resumes.createIndex({ user_id: 1 });

// Educations Collection
if (profileDb.getCollectionInfos({ name: 'educations' }).length === 0) {
  profileDb.createCollection('educations');
}
profileDb.educations.createIndex({ user_id: 1 });

// Experiences Collection
if (profileDb.getCollectionInfos({ name: 'experiences' }).length === 0) {
  profileDb.createCollection('experiences');
}
profileDb.experiences.createIndex({ user_id: 1 });

// Certificates Collection
if (profileDb.getCollectionInfos({ name: 'certificates' }).length === 0) {
  profileDb.createCollection('certificates');
}
profileDb.certificates.createIndex({ user_id: 1 });

// Outbox Collection
if (profileDb.getCollectionInfos({ name: 'outbox' }).length === 0) {
  profileDb.createCollection('outbox');
}
profileDb.outbox.createIndex({ published_at: 1 }, { partialFilterExpression: { published_at: null } });

print(' searchjob_profiles initialized successfully.');

// 2. Notification Service Database
const ntfDb = db.getSiblingDB('searchjob_notifications');
print('Initializing collections & indexes for searchjob_notifications...');

if (ntfDb.getCollectionInfos({ name: 'notifications' }).length === 0) {
  ntfDb.createCollection('notifications');
}
ntfDb.notifications.createIndex({ recipient_id: 1, created_at: -1 });
ntfDb.notifications.createIndex({ recipient_id: 1, 'metadata.eventId': 1 }, {
  unique: true,
  partialFilterExpression: { 'metadata.eventId': { $type: 'string' } }
});
ntfDb.notifications.createIndex({ status: 1 }, { partialFilterExpression: { status: 'pending' } });

if (ntfDb.getCollectionInfos({ name: 'notification_templates' }).length === 0) {
  ntfDb.createCollection('notification_templates');
}
ntfDb.notification_templates.createIndex({ type: 1, channel: 1 }, { unique: true });

print(' searchjob_notifications initialized successfully.');
print('All Cloud MongoDB setup complete!');

