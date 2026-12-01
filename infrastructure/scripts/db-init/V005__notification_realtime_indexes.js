const migrationName = 'V005__notification_realtime_indexes';
const migrationLedger = db.getSiblingDB('searchjob_migrations').getCollection('schema_migrations');

if (!migrationLedger.findOne({ _id: migrationName })) {
  const notificationDb = db.getSiblingDB('searchjob_notifications');
  notificationDb.notifications.createIndex(
    { recipient_id: 1, created_at: 1, _id: 1 },
    { name: 'recipient_created_cursor_idx' }
  );
  notificationDb.email_deliveries.createIndex(
    { status: 1, next_retry_at: 1 },
    { name: 'email_status_retry_idx' }
  );
  notificationDb.email_deliveries.createIndex(
    { recipient_id: 1, status: 1, created_at: -1 },
    { name: 'email_recipient_status_idx' }
  );
  notificationDb.notification_devices.createIndex(
    { recipientId: 1, updatedAt: -1 },
    { name: 'device_recipient_idx' }
  );
  notificationDb.push_deliveries.createIndex(
    { status: 1, nextRetryAt: 1 },
    { name: 'push_status_retry_idx' }
  );
  notificationDb.push_deliveries.createIndex(
    { recipientId: 1, createdAt: -1 },
    { name: 'push_recipient_idx' }
  );
  migrationLedger.insertOne({ _id: migrationName, appliedAt: new Date() });
  print('Notification realtime indexes created');
} else {
  print('Notification realtime indexes already created');
}
