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

// 3. Chat Service Database (Lightweight 1-on-1 Chat with Native TTL)
const chatDb = db.getSiblingDB('searchjob_chat');
print('Initializing collections & TTL indexes for searchjob_chat...');

if (chatDb.getCollectionInfos({ name: 'conversations' }).length === 0) {
  chatDb.createCollection('conversations');
}
chatDb.conversations.createIndex({ appId: 1 }, { unique: true, name: 'conv_app_unique_idx' });
chatDb.conversations.createIndex({ candidateId: 1, updatedAt: -1, _id: -1 }, { name: 'conv_candidate_inbox_idx' });
chatDb.conversations.createIndex({ recruiterId: 1, updatedAt: -1, _id: -1 }, { name: 'conv_recruiter_inbox_idx' });
chatDb.conversations.createIndex({ expireAt: 1 }, { expireAfterSeconds: 0, name: 'conv_ttl_idx' });

if (chatDb.getCollectionInfos({ name: 'messages' }).length === 0) {
  chatDb.createCollection('messages');
}
chatDb.messages.createIndex({ convId: 1, _id: -1 }, { name: 'msg_conv_cursor_idx' });
chatDb.messages.createIndex({ convId: 1, senderId: 1, clientMsgId: 1 }, { unique: true, name: 'msg_idempotency_idx' });
chatDb.messages.createIndex({ expireAt: 1 }, { expireAfterSeconds: 0, name: 'msg_ttl_idx' });

if (chatDb.getCollectionInfos({ name: 'chat_blocks' }).length === 0) {
  chatDb.createCollection('chat_blocks');
}
chatDb.chat_blocks.createIndex({ candidateId: 1, recruiterId: 1 }, { unique: true, name: 'block_pair_unique_idx' });

print(' searchjob_chat initialized successfully.');

// 4. Blog Service Database (Markdown CMS & Cloudinary Media Assets)
{
  const blogDb = db.getSiblingDB('searchjob_blog');
  print('Initializing collections, validators & indexes for searchjob_blog...');

  const blogString = { bsonType: 'string' };
  const blogDate = { bsonType: 'date' };
  const blogInteger = { bsonType: ['int', 'long'] };
  const blogStatus = { enum: ['DRAFT', 'PUBLISHED', 'HIDDEN'] };

  function ensureBlogCollection(name, required, properties) {
    const validator = { $jsonSchema: { bsonType: 'object', required, properties } };
    if (blogDb.getCollectionInfos({ name }).length === 0) {
      blogDb.createCollection(name, { validator });
    } else {
      const result = blogDb.runCommand({ collMod: name, validator });
      if (result.ok !== 1) throw new Error(`Could not install validator for ${name}`);
    }
  }

  const blogAuditFields = {
    createdBy: blogString,
    updatedBy: blogString,
    createdAt: blogDate,
    updatedAt: blogDate,
    version: { ...blogInteger, minimum: 0 }
  };
  const blogMetadata = {
    _id: blogString,
    slug: { ...blogString, maxLength: 160, pattern: '^[a-z0-9]+(-[a-z0-9]+)*$' },
    ...blogAuditFields
  };
  const blogBaseRequired = Object.keys(blogMetadata);

  ensureBlogCollection('posts', [...blogBaseRequired, 'title', 'contentMarkdown', 'contentHtml', 'status', 'history'], {
    ...blogMetadata,
    title: { ...blogString, minLength: 1, maxLength: 200 },
    excerpt: { ...blogString, maxLength: 500 },
    contentMarkdown: { ...blogString, maxLength: 100000 },
    contentHtml: blogString,
    categoryId: blogString,
    coverImageId: blogString,
    firstPublishedAt: blogDate,
    status: blogStatus,
    history: {
      bsonType: 'array',
      minItems: 1,
      items: {
        bsonType: 'object',
        required: ['action', 'actorId', 'occurredAt', 'version', 'toStatus'],
        properties: {
          action: { enum: ['CREATED', 'UPDATED', 'PUBLISHED', 'HIDDEN'] },
          actorId: blogString,
          occurredAt: blogDate,
          version: { ...blogInteger, minimum: 0 },
          fromStatus: blogStatus,
          toStatus: blogStatus
        }
      }
    }
  });

  ensureBlogCollection('categories', [...blogBaseRequired, 'name'], {
    ...blogMetadata,
    name: { ...blogString, minLength: 1, maxLength: 100 }
  });

  const blogImage = {
    _id: blogString,
    cloudinaryPublicId: blogString,
    secureUrl: { ...blogString, pattern: '^https://' },
    format: { enum: ['jpg', 'png', 'webp'] },
    width: { ...blogInteger, minimum: 1 },
    height: { ...blogInteger, minimum: 1 },
    uploadedBy: blogString,
    createdAt: blogDate
  };
  ensureBlogCollection('media_assets', Object.keys(blogImage), blogImage);

  blogDb.posts.createIndex({ slug: 1 }, { name: 'blog_post_slug_unique', unique: true });
  blogDb.posts.createIndex({ status: 1, firstPublishedAt: -1, _id: -1 }, { name: 'blog_public_posts' });
  blogDb.posts.createIndex({ categoryId: 1, status: 1, firstPublishedAt: -1, _id: -1 }, { name: 'blog_public_posts_by_category' });
  blogDb.posts.createIndex({ updatedAt: -1, _id: -1 }, { name: 'blog_admin_posts' });
  blogDb.posts.createIndex({ status: 1, updatedAt: -1, _id: -1 }, { name: 'blog_admin_posts_by_status' });
  blogDb.categories.createIndex({ slug: 1 }, { name: 'blog_category_slug_unique', unique: true });
  blogDb.media_assets.createIndex({ cloudinaryPublicId: 1 }, { name: 'blog_cloudinary_asset_unique', unique: true });

  print(' searchjob_blog initialized successfully.');
}
print('All Cloud MongoDB setup complete!');

