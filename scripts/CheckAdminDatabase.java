import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.HashMap;
import java.util.Properties;

/** Read-only connectivity and admin account checks. Never prints credentials. */
class CheckAdminDatabase {
    public static void main(String[] args) throws Exception {
        var env = new HashMap<String, String>();
        for (var line : Files.readAllLines(Path.of(".env"), StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.stripLeading().startsWith("#") || !line.contains("=")) continue;
            var item = line.split("=", 2);
            var value = item[1].strip();
            if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'")))) value = value.substring(1, value.length() - 1);
            env.put(item[0].strip(), value);
        }
        for (var prefix : new String[] { "AUTH", "COMPANY", "JOBS", "PAY" }) {
            var props = new Properties();
            props.setProperty("user", env.getOrDefault(prefix + "_DB_USER", ""));
            props.setProperty("password", env.getOrDefault(prefix + "_DB_PASSWORD", ""));
            props.setProperty("connectTimeout", "10");
            props.setProperty("socketTimeout", "10");
            try (var connection = DriverManager.getConnection(env.get(prefix + "_DB_URL"), props)) {
                connection.setReadOnly(true);
                System.out.println(prefix + "_DB=CONNECTED");
                if (prefix.equals("AUTH")) {
                    try (var statement = connection.createStatement(); var result = statement.executeQuery("SELECT count(*) FROM auth.users u JOIN auth.user_roles ur ON ur.user_id=u.id JOIN auth.roles r ON r.id=ur.role_id WHERE r.name='ADMIN' AND u.status='ACTIVE'")) {
                        result.next();
                        System.out.println("ACTIVE_ADMIN_ACCOUNTS=" + result.getInt(1));
                    }
                    try (var statement = connection.createStatement(); var result = statement.executeQuery("SELECT u.email FROM auth.users u JOIN auth.user_roles ur ON ur.user_id=u.id JOIN auth.roles r ON r.id=ur.role_id WHERE r.name='ADMIN' AND u.status='ACTIVE' ORDER BY u.created_at LIMIT 5")) {
                        while (result.next()) System.out.println("ADMIN_LOGIN_EMAIL=" + result.getString(1));
                    }
                    if (args.length > 0) {
                        try (var statement = connection.prepareStatement("SELECT EXISTS(SELECT 1 FROM auth.users u JOIN auth.user_roles ur ON ur.user_id=u.id JOIN auth.roles r ON r.id=ur.role_id WHERE u.email=? AND r.name='ADMIN' AND u.status='ACTIVE')")) {
                            statement.setString(1, args[0]);
                            try (var result = statement.executeQuery()) {
                                result.next();
                                System.out.println("REQUESTED_ADMIN_ACCOUNT=" + result.getBoolean(1));
                            }
                        }
                    }
                }
            } catch (java.sql.SQLException ex) {
                System.out.println(prefix + "_DB=FAILED SQLSTATE=" + ex.getSQLState() + " TYPE=" + ex.getClass().getSimpleName());
            }
        }
    }
}
