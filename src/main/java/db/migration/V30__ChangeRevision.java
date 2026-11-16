package db.migration;

import java.util.ArrayList;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** La revisión cambia en la misma transacción que los datos, también para escrituras SQL. */
public class V30__ChangeRevision extends BaseJavaMigration {
    @Override public Integer getChecksum() { return 2026111601; }

    @Override public void migrate(Context context) throws Exception {
        var connection = context.getConnection();
        boolean postgres = connection.getMetaData().getDatabaseProductName().equals("PostgreSQL");
        var tables = new ArrayList<String>();
        try (var query = connection.prepareStatement("SELECT table_name FROM information_schema.tables WHERE table_schema = ? AND table_type = 'BASE TABLE' ORDER BY table_name")) {
            query.setString(1, connection.getSchema());
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    String table = rows.getString(1);
                    if (!table.equalsIgnoreCase("flyway_schema_history")) tables.add(table);
                }
            }
        }
        try (var sql = connection.createStatement()) {
            sql.execute("CREATE TABLE app_change_revision (id INTEGER PRIMARY KEY CHECK (id = 1), revision VARCHAR(36) NOT NULL)");
            sql.execute("INSERT INTO app_change_revision VALUES (1, '" + java.util.UUID.randomUUID() + "')");
            if (postgres) sql.execute("""
                    CREATE FUNCTION app_touch_revision() RETURNS trigger LANGUAGE plpgsql AS $$
                    BEGIN
                      UPDATE app_change_revision SET revision = gen_random_uuid()::text WHERE id = 1;
                      RETURN NULL;
                    END $$
                    """);
            for (String table : tables) {
                String quoted = "\"" + table.replace("\"", "\"\"") + "\"";
                if (postgres) {
                    sql.execute("CREATE TRIGGER app_revision_write AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON " + quoted
                            + " FOR EACH STATEMENT EXECUTE FUNCTION app_touch_revision()");
                } else {
                    // H2 solo para desarrollo/pruebas. Fuente compilada por H2, sin dependencia de H2 en producción.
                    sql.execute("CREATE TRIGGER \"app_revision_" + table.replace("\"", "\"\"")
                            + "\" AFTER INSERT, UPDATE, DELETE ON " + quoted + " FOR EACH ROW AS $$"
                            + "org.h2.api.Trigger create() { return new org.h2.api.Trigger() {"
                            + " public void fire(java.sql.Connection c, Object[] oldRow, Object[] newRow) throws java.sql.SQLException {"
                            + " try (var p = c.prepareStatement(\"UPDATE app_change_revision SET revision = ? WHERE id = 1\")) {"
                            + " p.setString(1, java.util.UUID.randomUUID().toString()); p.executeUpdate(); }"
                            + " } }; } $$");
                }
            }
        }
    }
}
