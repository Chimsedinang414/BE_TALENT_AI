const migrationName = 'V006__notification_subscription_activated_type';
const migrationLedger = db.getSiblingDB('searchjob_migrations').getCollection('schema_migrations');

if (!migrationLedger.findOne({ _id: migrationName })) {
  const notificationDb = db.getSiblingDB('searchjob_notifications');
  const collection = notificationDb.getCollectionInfos({ name: 'notifications' })[0];
  const validator = collection && collection.options && collection.options.validator;
  const allowedTypes = validator && validator.$jsonSchema
    && validator.$jsonSchema.properties && validator.$jsonSchema.properties.type
    && validator.$jsonSchema.properties.type.enum;

  if (Array.isArray(allowedTypes) && !allowedTypes.includes('subscription_activated')) {
    allowedTypes.push('subscription_activated');
    const result = notificationDb.runCommand({
      collMod: 'notifications',
      validator,
      validationLevel: collection.options.validationLevel || 'strict',
      validationAction: collection.options.validationAction || 'error'
    });
    if (result.ok !== 1) throw new Error('Unable to add subscription_activated notification type');
  }

  migrationLedger.insertOne({ _id: migrationName, appliedAt: new Date() });
  print('Notification type validator updated');
} else {
  print('Notification type validator already updated');
}
