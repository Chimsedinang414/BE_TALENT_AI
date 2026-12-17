(() => {
  const migrationName = 'V008__blog_schema_and_indexes';
  const ledger = db.getSiblingDB('searchjob_migrations').getCollection('schema_migrations');
  const blogDb = db.getSiblingDB('searchjob_blog');

  // Provision the local user when credentials are first supplied, including on an existing volume.
  if (process.env.BLOG_DB_PASSWORD && !blogDb.getUser('svc_blog')) {
    blogDb.createUser({
      user: 'svc_blog',
      pwd: process.env.BLOG_DB_PASSWORD,
      roles: [{ role: 'readWrite', db: 'searchjob_blog' }]
    });
  }

  const string = { bsonType: 'string' };
  const date = { bsonType: 'date' };
  const integer = { bsonType: ['int', 'long'] };
  const status = { enum: ['DRAFT', 'PUBLISHED', 'HIDDEN'] };

  const ensureCollection = (database, name, required, properties) => {
    const validator = { $jsonSchema: { bsonType: 'object', required, properties } };
    if (database.getCollectionInfos({ name }).length === 0) {
      database.createCollection(name, { validator });
    } else {
      const result = database.runCommand({ collMod: name, validator });
      if (result.ok !== 1) throw new Error(`Could not install validator for ${name}`);
    }
  };

  if (!ledger.findOne({ _id: migrationName })) {
    const auditFields = {
      createdBy: string,
      updatedBy: string,
      createdAt: date,
      updatedAt: date,
      version: { ...integer, minimum: 0 }
    };
    const metadata = {
      _id: string,
      slug: { ...string, maxLength: 160, pattern: '^[a-z0-9]+(-[a-z0-9]+)*$' },
      ...auditFields
    };
    const required = Object.keys(metadata);

    ensureCollection(blogDb, 'posts', [...required, 'title', 'contentMarkdown', 'contentHtml', 'status', 'history'], {
      ...metadata,
      title: { ...string, minLength: 1, maxLength: 200 },
      excerpt: { ...string, maxLength: 500 },
      contentMarkdown: { ...string, maxLength: 100000 },
      contentHtml: string,
      categoryId: string,
      coverImageId: string,
      firstPublishedAt: date,
      status,
      history: {
        bsonType: 'array',
        minItems: 1,
        items: {
          bsonType: 'object',
          required: ['action', 'actorId', 'occurredAt', 'version', 'toStatus'],
          properties: {
            action: { enum: ['CREATED', 'UPDATED', 'PUBLISHED', 'HIDDEN'] },
            actorId: string,
            occurredAt: date,
            version: { ...integer, minimum: 0 },
            fromStatus: status,
            toStatus: status
          }
        }
      }
    });
    ensureCollection(blogDb, 'categories', [...required, 'name'], {
      ...metadata,
      name: { ...string, minLength: 1, maxLength: 100 }
    });
    const image = {
      _id: string,
      cloudinaryPublicId: string,
      secureUrl: { ...string, pattern: '^https://' },
      format: { enum: ['jpg', 'png', 'webp'] },
      width: { ...integer, minimum: 1 },
      height: { ...integer, minimum: 1 },
      uploadedBy: string,
      createdAt: date
    };
    ensureCollection(blogDb, 'media_assets', Object.keys(image), image);

    blogDb.posts.createIndex({ slug: 1 }, { name: 'blog_post_slug_unique', unique: true });
    blogDb.posts.createIndex({ status: 1, firstPublishedAt: -1, _id: -1 }, { name: 'blog_public_posts' });
    blogDb.posts.createIndex({ categoryId: 1, status: 1, firstPublishedAt: -1, _id: -1 },
      { name: 'blog_public_posts_by_category' });
    blogDb.posts.createIndex({ updatedAt: -1, _id: -1 }, { name: 'blog_admin_posts' });
    blogDb.posts.createIndex({ status: 1, updatedAt: -1, _id: -1 }, { name: 'blog_admin_posts_by_status' });
    blogDb.categories.createIndex({ slug: 1 }, { name: 'blog_category_slug_unique', unique: true });
    blogDb.media_assets.createIndex({ cloudinaryPublicId: 1 }, { name: 'blog_cloudinary_asset_unique', unique: true });
    ledger.insertOne({ _id: migrationName, appliedAt: new Date() });
    print(`Applied ${migrationName}`);
  }
})();
