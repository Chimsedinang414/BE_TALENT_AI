import { config } from "dotenv";
import { defineConfig } from "prisma/config";
import { createMatchingDatabaseUrl } from "./src/config/matching-database-url.js";

config({ path: "../../.env" });

export default defineConfig({
    schema: "prisma/schema.prisma",
    datasource: {
        url: createMatchingDatabaseUrl(process.env),
    },
});
