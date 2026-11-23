const migrationName = 'V003__profile_job_preferences';
const ledger = db.getSiblingDB('searchjob_migrations').getCollection('schema_migrations');

if (ledger.findOne({ _id: migrationName })) {
  print(`MongoDB migration ${migrationName} already applied`);
  quit(0);
}

const profileDb = db.getSiblingDB('searchjob_profiles');
if (profileDb.getCollectionInfos({ name: 'profiles' }).length === 0) {
  profileDb.createCollection('profiles');
}

profileDb.runCommand({
  collMod: 'profiles',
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
        location: { bsonType: 'string' },
        avatar_url: { bsonType: 'string' },
        avatar_public_id: { bsonType: 'string' },
        dob: { bsonType: 'date' },
        gender: { bsonType: 'string' },
        address: { bsonType: 'string' },
        desired_job_title: { bsonType: 'string' },
        min_desired_salary: { bsonType: 'long' },
        max_desired_salary: { bsonType: 'long' },
        currency: { bsonType: 'string' },
        desired_location: { bsonType: 'string' },
        desired_locations: { bsonType: 'array', items: { bsonType: 'string' } },
        years_of_experience: { bsonType: 'int' },
        experience_level: { bsonType: 'string' },
        desired_industries: { bsonType: 'array', items: { bsonType: 'string' } },
        salary_negotiable: { bsonType: 'bool' },
        current_seniority_levels: { bsonType: 'array', items: { bsonType: 'string' } },
        employment_types: { bsonType: 'array', items: { bsonType: 'string' } },
        work_mode: { bsonType: 'string', enum: ['ONSITE', 'HYBRID', 'REMOTE'] },
        work_preferences: {
          bsonType: 'object',
          properties: {
            hybrid: { bsonType: 'bool' },
            thirteenth_month_salary: { bsonType: 'bool' },
            health_insurance: { bsonType: 'bool' }
          }
        },
        job_search_status: { bsonType: 'string' },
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

ledger.insertOne({ _id: migrationName, appliedAt: new Date() });
print(`MongoDB migration ${migrationName} applied`);
