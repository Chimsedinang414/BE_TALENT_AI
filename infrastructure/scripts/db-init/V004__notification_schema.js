// Keep MongoDB validation aligned with NotificationType and NotificationChannel.
const migrationName = 'V004__notification_schema';
const migrationLedger = db.getSiblingDB('searchjob_migrations').getCollection('schema_migrations');
if (!migrationLedger.findOne({ _id: migrationName })) {
  const notificationDb = db.getSiblingDB('searchjob_notifications');
  const result = notificationDb.runCommand({
    collMod: 'notifications',
    validator: {
      $jsonSchema: {
        bsonType: 'object',
        required: ['recipient_id', 'type', 'channel', 'status', 'created_at'],
        properties: {
          recipient_id: { bsonType: 'string' },
          recipient_email: { bsonType: ['string', 'null'] },
          type: { enum: [
            'application_submitted', 'application_status_changed',
            'interview_invited', 'interview_updated', 'interview_cancelled',
            'interview_result', 'job_recommended', 'recruiter_new_application',
            'application_withdrawn', 'interview_response', 'company_verification',
            'job_moderated', 'payment_completed', 'payment_failed',
            'subscription_expiring', 'subscription_expired', 'auth_otp_requested', 'password_changed',
            'account_locked', 'report_update', 'system',
            // Legacy codes from V001, retained for existing records.
            'application_created', 'job_recommendation'
          ] },
          channel: { enum: ['email', 'in_app', 'in_app_and_email', 'push'] },
          status: { enum: ['pending', 'sent', 'failed', 'read'] },
          subject: { bsonType: 'string' },
          body: { bsonType: 'string' },
          action_url: { bsonType: ['string', 'null'] },
          metadata: { bsonType: ['object', 'null'] },
          is_read: { bsonType: 'bool' },
          retry_count: { bsonType: 'int' },
          sent_at: { bsonType: ['date', 'null'] },
          read_at: { bsonType: ['date', 'null'] },
          created_at: { bsonType: 'date' }
        }
      }
    }
  });
  if (result.ok !== 1) throw new Error('Unable to update notifications validator');
  notificationDb.notifications.createIndex({ recipient_id: 1, is_read: 1, created_at: -1 });
  migrationLedger.insertOne({ _id: migrationName, appliedAt: new Date() });
  print('Notification schema updated');
} else {
  print('Notification schema already updated');
}
