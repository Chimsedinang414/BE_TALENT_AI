export function createMatchingDatabaseUrl(
    environment: NodeJS.ProcessEnv,
): string {
    const directUrl = environment.MATCHING_DB_URL?.trim();
    if (directUrl) {
        return directUrl;
    }

    const password = environment.MATCHING_DB_PASSWORD;
    if (!password) {
        throw new Error("MATCHING_DB_PASSWORD is required");
    }

    const host = environment.MATCHING_DB_HOST ?? "localhost";
    const port = environment.MATCHING_DB_PORT ?? "15432";
    const databaseName = environment.MATCHING_DB_NAME ?? "searchjob_matching";
    const user = environment.MATCHING_DB_USER ?? "svc_matching";
    const schema = environment.MATCHING_DB_SCHEMA ?? "matching";
    const sslMode = environment.MATCHING_DB_SSLMODE?.trim();

    const databaseUrl = new URL("postgresql://localhost");
    databaseUrl.hostname = host;
    databaseUrl.port = port;
    databaseUrl.username = user;
    databaseUrl.password = password;
    databaseUrl.pathname = `/${databaseName}`;
    databaseUrl.searchParams.set("schema", schema);
    if (sslMode) {
        databaseUrl.searchParams.set("sslmode", sslMode);
    }
    return databaseUrl.toString();
}
