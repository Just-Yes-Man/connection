package connectionFramework.server;

import connectionFramework.pool.ConnectionPool;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public final class CrudService {

    private final ConnectionPool pool;
    private static final String TABLE = "admin.personas";

    public CrudService(ConnectionPool pool) {
        this.pool = pool;
    }

    public void initSchema() throws SQLException {
        String createSchema = "CREATE SCHEMA IF NOT EXISTS admin";
        String ddl = """
                CREATE TABLE IF NOT EXISTS admin.personas (
                    id SERIAL PRIMARY KEY,
                    nombre VARCHAR(120) NOT NULL,
                    correo VARCHAR(180) NOT NULL UNIQUE
                )
                """;

        try (Connection c = pool.acquire();
             Statement st = c.createStatement()) {
            st.execute(createSchema);
            st.execute(ddl);
        }
    }

    public long create(String nombre, String correo) throws SQLException {
        String sql = "INSERT INTO " + TABLE + "(nombre, correo) VALUES (?, ?)";

        try (Connection c = pool.acquire();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nombre);
            ps.setString(2, correo);
            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getLong(1);
            }
        }
        throw new SQLException("No se pudo obtener el id generado.");
    }

    public String read(long id) throws SQLException {
        String sql = "SELECT id, nombre, correo FROM " + TABLE + " WHERE id = ?";

        try (Connection c = pool.acquire();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, id);

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return "NOT_FOUND";
                return formatRow(rs.getLong("id"), rs.getString("nombre"), rs.getString("correo"));
            }
        }
    }

    public List<String> readAll() throws SQLException {
        String sql = "SELECT id, nombre, correo FROM " + TABLE + " ORDER BY id";
        List<String> rows = new ArrayList<>();

        try (Connection c = pool.acquire();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rows.add(formatRow(rs.getLong("id"), rs.getString("nombre"), rs.getString("correo")));
            }
        }
        return rows;
    }

    public int update(long id, String nombre, String correo) throws SQLException {
        String sql = "UPDATE " + TABLE + " SET nombre = ?, correo = ? WHERE id = ?";

        try (Connection c = pool.acquire();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, nombre);
            ps.setString(2, correo);
            ps.setLong(3, id);
            return ps.executeUpdate();
        }
    }

    public int delete(long id) throws SQLException {
        String sql = "DELETE FROM " + TABLE + " WHERE id = ?";

        try (Connection c = pool.acquire();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, id);
            return ps.executeUpdate();
        }
    }

    private String formatRow(long id, String nombre, String correo) {
        return "id=" + id + ",nombre=" + safe(nombre) + ",correo=" + safe(correo);
    }

    private String safe(String value) {
        return value.replace("|", "/").replace("\n", " ").replace("\r", " ");
    }
}
