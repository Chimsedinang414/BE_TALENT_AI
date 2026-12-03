package com.searchjob.profile;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

// Administrative initializer, not a normal test: it writes to configured databases.
@EnabledIfEnvironmentVariable(named = "RUN_MONGO_ATLAS_INIT", matches = "true")
public class MongoAtlasInitTest {

    @Test
    void initializeAtlasCollectionsAndIndexes() {
        String mongoUri = System.getenv("PROFILE_MONGO_URI");
        if (mongoUri == null || mongoUri.isBlank()) {
            mongoUri = System.getenv("PROFILE_MONGO_URL");
        }
        if (mongoUri == null || mongoUri.isBlank()) {
            try {
                Path envPath = Path.of("../../.env");
                if (!Files.exists(envPath)) {
                    envPath = Path.of(".env");
                }
                if (Files.exists(envPath)) {
                    for (String line : Files.readAllLines(envPath)) {
                        line = line.trim();
                        if (line.startsWith("PROFILE_MONGO_URI=") && line.length() > "PROFILE_MONGO_URI=".length()) {
                            String val = line.substring("PROFILE_MONGO_URI=".length()).trim();
                            if (!val.isBlank()) mongoUri = val;
                        }
                        if (line.startsWith("PROFILE_MONGO_URL=") && line.length() > "PROFILE_MONGO_URL=".length()) {
                            String val = line.substring("PROFILE_MONGO_URL=".length()).trim();
                            if (!val.isBlank() && (mongoUri == null || mongoUri.isBlank())) {
                                mongoUri = val;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        if (mongoUri == null || mongoUri.isBlank()) {
            System.out.println("No PROFILE_MONGO_URI found.");
            return;
        }

        System.out.println("Connecting to MongoDB Atlas to initialize schemas...");
        try (MongoClient client = MongoClients.create(mongoUri)) {
            // 1. searchjob_profiles database
            MongoDatabase profileDb = client.getDatabase("searchjob_profiles");
            Set<String> existing = new HashSet<>();
            for (String name : profileDb.listCollectionNames()) {
                existing.add(name);
            }

            createIfNotExists(profileDb, existing, "profiles");
            profileDb.getCollection("profiles").createIndex(Indexes.ascending("user_id"), new IndexOptions().unique(true));
            profileDb.getCollection("profiles").createIndex(Indexes.ascending("skills"));
            profileDb.getCollection("profiles").createIndex(Indexes.ascending("privacy.is_searchable"));

            createIfNotExists(profileDb, existing, "resumes");
            profileDb.getCollection("resumes").createIndex(Indexes.ascending("user_id"));

            createIfNotExists(profileDb, existing, "educations");
            profileDb.getCollection("educations").createIndex(Indexes.ascending("user_id"));

            createIfNotExists(profileDb, existing, "experiences");
            profileDb.getCollection("experiences").createIndex(Indexes.ascending("user_id"));

            createIfNotExists(profileDb, existing, "certificates");
            profileDb.getCollection("certificates").createIndex(Indexes.ascending("user_id"));

            createIfNotExists(profileDb, existing, "outbox");
            profileDb.getCollection("outbox").createIndex(
                    Indexes.ascending("published_at"),
                    new IndexOptions().partialFilterExpression(new Document("published_at", null))
            );

            System.out.println(">>> Initialized searchjob_profiles collections & indexes:");
            for (String name : profileDb.listCollectionNames()) {
                System.out.println("   ✓ " + name);
            }

            // 2. searchjob_notifications database
            MongoDatabase ntfDb = client.getDatabase("searchjob_notifications");
            Set<String> ntfExisting = new HashSet<>();
            for (String name : ntfDb.listCollectionNames()) {
                ntfExisting.add(name);
            }

            createIfNotExists(ntfDb, ntfExisting, "notifications");
            ntfDb.getCollection("notifications").createIndex(Indexes.descending("recipient_id", "created_at"));
            ntfDb.getCollection("notifications").createIndex(
                    Indexes.ascending("status"),
                    new IndexOptions().partialFilterExpression(new Document("status", "pending"))
            );

            createIfNotExists(ntfDb, ntfExisting, "notification_templates");
            ntfDb.getCollection("notification_templates").createIndex(Indexes.ascending("type", "channel"), new IndexOptions().unique(true));

            System.out.println(">>> Initialized searchjob_notifications collections & indexes:");
            for (String name : ntfDb.listCollectionNames()) {
                System.out.println("   ✓ " + name);
            }

            System.out.println(">>> ATLAS_INIT_COMPLETE_SUCCESSFULLY");
        }
    }

    private void createIfNotExists(MongoDatabase db, Set<String> existing, String colName) {
        if (!existing.contains(colName)) {
            db.createCollection(colName);
            existing.add(colName);
        }
    }
}

