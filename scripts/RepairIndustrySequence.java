import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.HashMap;
import java.util.Properties;

/** Diagnose seeded industry IDs. --apply only advances a lagging identity sequence.
 * Never changes an existing industry or resets/decreases a sequence.
 */
class RepairIndustrySequence {
    public static void main(String[] args) throws Exception {
        boolean apply = args.length == 1 && args[0].equals("--apply");
        var env = new HashMap<String, String>();
        for (var line : Files.readAllLines(Path.of(".env"))) {
            if (line.isBlank() || line.stripLeading().startsWith("#") || !line.contains("=")) continue;
            var parts = line.split("=", 2);
            var value = parts[1].strip();
            if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"") || value.startsWith("'") && value.endsWith("'"))) value = value.substring(1, value.length() - 1);
            env.put(parts[0].strip(), value);
        }
        var properties = new Properties();
        properties.setProperty("user", env.get("COMPANY_DB_USER"));
        properties.setProperty("password", env.get("COMPANY_DB_PASSWORD"));
        properties.setProperty("connectTimeout", "10");
        properties.setProperty("socketTimeout", "20");
        try (var connection = DriverManager.getConnection(env.get("COMPANY_DB_URL"), properties)) {
            connection.setAutoCommit(false);
            connection.setReadOnly(!apply);
            try (var statement = connection.createStatement()) {
                if (apply) {
                    statement.execute("SET LOCAL lock_timeout = '5s'");
                    statement.execute("LOCK TABLE company.industries IN SHARE ROW EXCLUSIVE MODE");
                }
                String sequence;
                try (var result = statement.executeQuery("SELECT pg_get_serial_sequence('company.industries','industry_id')")) {
                    result.next(); sequence = result.getString(1);
                }
                // Quote the catalog-returned identifier; never concatenate .env or user SQL.
                String quotedSequence;
                try (var query = connection.prepareStatement("SELECT format('%I.%I', n.nspname, c.relname) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE c.oid=?::regclass AND c.relkind='S'")) {
                    query.setString(1, sequence);
                    try (var result = query.executeQuery()) { if (!result.next()) throw new IllegalStateException("Industry identity sequence missing"); quotedSequence = result.getString(1); }
                }
                long maximum, current;
                boolean called;
                try (var result = statement.executeQuery("SELECT COALESCE(MAX(industry_id),0) FROM company.industries")) { result.next(); maximum = result.getLong(1); }
                try (var result = statement.executeQuery("SELECT last_value,is_called FROM " + quotedSequence)) { result.next(); current = result.getLong(1); called = result.getBoolean(2); }
                boolean behind = called ? current < maximum : current <= maximum;
                System.out.println("INDUSTRY_MAX_ID=" + maximum);
                System.out.println("SEQUENCE_LAST_VALUE=" + current);
                System.out.println("SEQUENCE_BEHIND=" + behind);
                if (apply && behind) {
                    try (var query = connection.prepareStatement("SELECT setval(?::regclass, ?, true)")) {
                        query.setString(1, sequence); query.setLong(2, Math.max(current, maximum)); query.execute();
                    }
                    System.out.println("SEQUENCE_ADVANCED_TO=" + Math.max(current, maximum));
                } else System.out.println(apply ? "NO_CHANGE_REQUIRED" : "DRY_RUN_NO_CHANGES");
                connection.commit();
            }
        } catch (java.sql.SQLException failure) {
            System.out.println("SEQUENCE_CHECK_FAILED SQLSTATE=" + failure.getSQLState());
            System.exit(1);
        }
    }
}
