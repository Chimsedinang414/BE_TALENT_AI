// =============================================================================
// V007 — Lightweight 1-on-1 Chat Schema, Native TTL Indexes & Notification Type
// =============================================================================
const migrationName = 'V007__chat_schema_and_ttl_indexes';
const migrationLedger = db.getSiblingDB('searchjob_migrations').getCollection('schema_migrations');

function ensureChatCollection(database, name, validator) {
  const exists = database.getCollectionInfos({ name }).length > 0;
  if (!exists) {
    database.createCollection(name, validator ? { validator } : {});
  } else if (validator) {
    database.runCommand({ collMod: name, validator });
  }
}

if (!migrationLedger.findOne({ _id: migrationName })) {
  const chatDb = db.getSiblingDB('searchjob_chat');

  if (process.env.CHAT_DB_PASSWORD && !chatDb.getUser('svc_chat')) {
    chatDb.createUser({
      user: 'svc_chat',
      pwd: process.env.CHAT_DB_PASSWORD,
      roles: [{ role: 'readWrite', db: 'searchjob_chat' }]
    });
  }

  ensureChatCollection(chatDb, 'conversations', {
    $jsonSchema: {
      bsonType: 'object',
      required: [
        '_id', 'appId', 'jobId', 'companyId', 'recruiterId', 'candidateId',
        'status', 'createdAt', 'updatedAt', 'expireAt'
      ],
      properties: {
        _id: { bsonType: 'string' },
        appId: { bsonType: 'string' },
        jobId: { bsonType: 'string' },
        companyId: { bsonType: 'string' },
        recruiterId: { bsonType: 'string' },
        candidateId: { bsonType: 'string' },
        status: { enum: ['PENDING_REPLY', 'ACTIVE', 'CLOSED'] },
        pendingMsgCount: { bsonType: 'int' },
        totalRecruiterMsgs: { bsonType: 'int' },
        recruiterUnread: { bsonType: 'int' },
        candidateUnread: { bsonType: 'int' },
        recruiterReadMsgId: { bsonType: ['string', 'null'] },
        candidateReadMsgId: { bsonType: ['string', 'null'] },
        snapshot: { bsonType: ['object', 'null'] },
        lastMsg: { bsonType: ['object', 'null'] },
        closedAt: { bsonType: ['date', 'null'] },
        createdAt: { bsonType: 'date' },
        updatedAt: { bsonType: 'date' },
        expireAt: { bsonType: 'date' }
      }
    }
  });

  // Minimal high-selectivity indexes to preserve MongoDB WiredTiger 256MB cache
  chatDb.conversations.createIndex({ appId: 1 }, { unique: true, name: 'conv_app_unique_idx' });
  chatDb.conversations.createIndex({ candidateId: 1, updatedAt: -1, _id: -1 }, { name: 'conv_candidate_inbox_idx' });
  chatDb.conversations.createIndex({ recruiterId: 1, updatedAt: -1, _id: -1 }, { name: 'conv_recruiter_inbox_idx' });
  chatDb.conversations.createIndex({ expireAt: 1 }, { expireAfterSeconds: 0, name: 'conv_ttl_idx' });

  ensureChatCollection(chatDb, 'messages', {
    $jsonSchema: {
      bsonType: 'object',
      required: ['_id', 'convId', 'senderId', 'clientMsgId', 'type', 'content', 'createdAt', 'expireAt'],
      properties: {
        _id: { bsonType: 'string' },
        convId: { bsonType: 'string' },
        senderId: { bsonType: 'string' },
        clientMsgId: { bsonType: 'string' },
        type: { enum: ['text', 'system'] },
        content: { bsonType: 'string', maxLength: 2000 },
        createdAt: { bsonType: 'date' },
        expireAt: { bsonType: 'date' }
      }
    }
  });

  chatDb.messages.createIndex({ convId: 1, _id: -1 }, { name: 'msg_conv_cursor_idx' });
  chatDb.messages.createIndex({ convId: 1, senderId: 1, clientMsgId: 1 }, { unique: true, name: 'msg_idempotency_idx' });
  chatDb.messages.createIndex({ expireAt: 1 }, { expireAfterSeconds: 0, name: 'msg_ttl_idx' });

  ensureChatCollection(chatDb, 'chat_blocks', {
    $jsonSchema: {
      bsonType: 'object',
      required: ['_id', 'candidateId', 'recruiterId', 'createdAt'],
      properties: {
        _id: { bsonType: 'string' },
        candidateId: { bsonType: 'string' },
        recruiterId: { bsonType: 'string' },
        createdAt: { bsonType: 'date' }
      }
    }
  });
  chatDb.chat_blocks.createIndex({ candidateId: 1, recruiterId: 1 }, { unique: true, name: 'block_pair_unique_idx' });

  // Allow 'chat_message' in searchjob_notifications.notifications validator for FCM/In-App push
  const notificationDb = db.getSiblingDB('searchjob_notifications');
  const ntfCollection = notificationDb.getCollectionInfos({ name: 'notifications' })[0];
  const validator = ntfCollection && ntfCollection.options && ntfCollection.options.validator;
  const allowedTypes = validator && validator.$jsonSchema
    && validator.$jsonSchema.properties && validator.$jsonSchema.properties.type
    && validator.$jsonSchema.properties.type.enum;

  if (Array.isArray(allowedTypes) && !allowedTypes.includes('chat_message')) {
    allowedTypes.push('chat_message');
    const modResult = notificationDb.runCommand({
      collMod: 'notifications',
      validator,
      validationLevel: ntfCollection.options.validationLevel || 'strict',
      validationAction: ntfCollection.options.validationAction || 'error'
    });
    if (modResult.ok !== 1) {
      throw new Error('Unable to add chat_message notification type');
    }
  }

  migrationLedger.insertOne({ _id: migrationName, appliedAt: new Date() });
  print('Chat schema, TTL indexes, and chat_message notification type initialized');
} else {
  print('Chat schema migration already applied');
}
