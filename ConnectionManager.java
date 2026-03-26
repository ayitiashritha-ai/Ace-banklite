package com.acebank.lite.util;

import org.apache.ibatis.jdbc.ScriptRunner;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.logging.Logger;

/**
 * Provides a fresh JDBC connection per call.
 * Schema initialisation runs exactly once across the app lifetime.
 */
public final class ConnectionManager {

    private static volatile boolean isSchemaInitialized = false;
    static final Logger log = Logger.getLogger(ConnectionManager.class.getName());

    private ConnectionManager() {
    }

    /**
     * Returns a brand-new JDBC connection every time.
     * Callers (DAOs) are responsible for closing it — this is safe because
     * each call creates its own connection, not a shared singleton.
     */
    public static Connection getConnection() throws SQLException {
        Connection conn = createFreshConnection();

        // Run the SQL init script exactly once — on the very first successful connect
        if (!isSchemaInitialized) {
            synchronized (ConnectionManager.class) {
                if (!isSchemaInitialized) { // double-checked locking
                    String scriptPath = ConfigLoader.getProperty(ConfigKeys.DB_SCRIPT_PATH);
                    if (scriptPath != null) {
                        runInitScript(conn, scriptPath);
                    }
                    isSchemaInitialized = true;
                }
            }
        }

        return conn;
    }

    // ── private helpers ──────────────────────────────────────────────────────

    private static Connection createFreshConnection() throws SQLException {
        try {
            String url = ConfigLoader.getProperty(ConfigKeys.DB_URL);
            String user = ConfigLoader.getProperty(ConfigKeys.DB_USER);
            String pass = ConfigLoader.getProperty(ConfigKeys.DB_PWD);
            String driverName = ConfigLoader.getProperty(ConfigKeys.DB_MYSQL_DRIVER);

            Class.forName(driverName);
            Connection conn = DriverManager.getConnection(url, user, pass);
            log.fine("New DB connection established.");
            return conn;

        } catch (ClassNotFoundException e) {
            throw new SQLException("JDBC driver not found: " + e.getMessage(), e);
        } catch (Exception e) {
            log.severe("DB connection failed: " + e.getMessage());
            throw new SQLException("Could not connect to database: " + e.getMessage(), e);
        }
    }

    private static void runInitScript(Connection conn, String path) {
        String normalizedPath = path.startsWith("/") ? path : "/" + path;
        try (InputStream is = ConnectionManager.class.getResourceAsStream(normalizedPath)) {
            if (is == null) {
                log.warning("SQL init script not found at: " + normalizedPath);
                return;
            }
            ScriptRunner runner = new ScriptRunner(conn);
            runner.setLogWriter(null); // suppress verbose output
            runner.setStopOnError(false); // IF NOT EXISTS guards handle this
            runner.runScript(new BufferedReader(new InputStreamReader(is)));
            log.info("SQL schema checked / initialised.");
        } catch (Exception e) {
            log.severe("SQL init error: " + e.getMessage());
        }
    }
}