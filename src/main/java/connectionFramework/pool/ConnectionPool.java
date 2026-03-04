package connectionFramework.pool;

import connectionFramework.config.DbPoolConfig;
import connectionFramework.factory.ConnectionFactory;
import connectionFramework.factory.PostgresConnectionFactory;
import connectionFramework.metrics.PoolMetrics;
import connectionFramework.strategy.ConnectionValidator;
import connectionFramework.strategy.DefaultValidator;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalTime;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * ConnectionPool (mini-framework educativo)
 *
 * Patrones aplicados:
 * - Object Pool: reutiliza conexiones físicas (objetos costosos).
 * - Proxy: intercepta close() y devuelve la conexión al pool (release).
 * - Singleton controlado: una instancia por aplicación (init/get).
 *
 * Extra didáctico:
 * - Trazabilidad por ID de conexión física.
 * - Métricas (PoolMetrics) para observar reutilización, creación y timeouts.
 * - Logs de eventos: CREATE / BORROW / RETURN / TIMEOUT / INVALID / DISCARD.
 */
public final class ConnectionPool {

    // ========== Singleton ==========
    private static volatile ConnectionPool INSTANCE;

    public static ConnectionPool init(DbPoolConfig cfg) throws SQLException {
        if (INSTANCE == null) {
            synchronized (ConnectionPool.class) {
                if (INSTANCE == null) {
                    INSTANCE = new ConnectionPool(cfg);
                }
            }
        }
        return INSTANCE;
    }

    public static ConnectionPool get() {
        ConnectionPool p = INSTANCE;
        if (p == null) throw new IllegalStateException("Pool no inicializado. Llama ConnectionPool.init(cfg).");
        return p;
    }

    // ========== Dependencias ==========
    private final DbPoolConfig cfg;
    private final ConnectionFactory factory;
    private final ConnectionValidator validator;

    // ========== Object Pool ==========
    private final BlockingQueue<Connection> available;

    // Conexiones físicas "vivas" en este instante (no histórico)
    private final AtomicInteger createdNow = new AtomicInteger(0);

    // Conexiones prestadas actualmente
    private final AtomicInteger inUse = new AtomicInteger(0);

    // ========== Métricas + IDs ==========
    private final PoolMetrics metrics = new PoolMetrics();

    // Asignación de IDs a conexiones físicas para rastrear reutilización
    private final AtomicLong idSeq = new AtomicLong(0);
    private final ConcurrentHashMap<Connection, Long> connIds = new ConcurrentHashMap<>();

    // Logging en consola: true para clase/práctica
    private final boolean logEvents = true;

    private ConnectionPool(DbPoolConfig cfg) throws SQLException {
        this.cfg = cfg;
        this.factory = new PostgresConnectionFactory(cfg);
        this.validator = new DefaultValidator(cfg);

        this.available = new LinkedBlockingQueue<>();

        // Pre-crear minSize conexiones físicas
        for (int i = 0; i < cfg.minSize; i++) {
            available.offer(newPhysicalConnection(false));
        }
    }

    // ========= API de observación =========

    public PoolMetrics getMetrics() {
        return metrics;
    }

    /** Snapshot compacto para monitor periódico. */
    public String snapshot() {
        return "pool{inUse=" + inUse.get()
                + ", available=" + available.size()
                + ", createdNow=" + createdNow.get()
                + ", max=" + cfg.maxSize
                + "} " + metrics.snapshotLine();
    }

    // ========= Creación y destrucción de conexiones físicas =========

    /**
     * Crea una conexión física real (DriverManager) usando la Factory.
     * onDemand=false cuando se crea al inicio (preCreate)
     * onDemand=true cuando se crea porque no había disponibles.
     */
    private Connection newPhysicalConnection(boolean onDemand) throws SQLException {
        int current = createdNow.incrementAndGet();
        if (current > cfg.maxSize) {
            createdNow.decrementAndGet();
            throw new SQLException("Se alcanzó maxSize del pool: " + cfg.maxSize);
        }

        Connection c = factory.create();

        // Normalización: importante para reuso seguro
        c.setAutoCommit(true);

        // Asignar ID
        long id = idSeq.incrementAndGet();
        connIds.put(c, id);

        // Métricas
        metrics.created.incrementAndGet();
        if (onDemand) metrics.createdOnDemand.incrementAndGet();

        if (logEvents) log("CREATE", id, onDemand ? "onDemand" : "preCreate");
        return c;
    }

    private void closePhysical(Connection c) {
        long id = connIds.getOrDefault(c, -1L);

        try { c.close(); } catch (SQLException ignored) {}

        connIds.remove(c);
        createdNow.decrementAndGet();

        if (logEvents && id >= 0) log("CLOSE", id, "physical");
    }

    private long idOf(Connection c) {
        return connIds.getOrDefault(c, -1L);
    }

    // ========= Acquire / Release =========

    /**
     * Obtiene una conexión (proxy).
     * - Si hay disponible, se reutiliza.
     * - Si no hay, se crea una nueva (si no se alcanzó max).
     * - Si no se puede, falla por timeout.
     */
    public Connection acquire() throws SQLException {
        metrics.borrowed.incrementAndGet();
        Duration t = cfg.acquireTimeout;

        try {
            Connection physical = available.poll(t.toMillis(), TimeUnit.MILLISECONDS);

            if (physical != null) {
                // Reutilización
                metrics.reused.incrementAndGet();
                long id = idOf(physical);
                if (logEvents) log("BORROW", id, "reused");
            } else {
                // No había disponibles
                if (createdNow.get() < cfg.maxSize) {
                    physical = newPhysicalConnection(true);
                    long id = idOf(physical);
                    if (logEvents) log("BORROW", id, "new");
                } else {
                    metrics.timeouts.incrementAndGet();
                    if (logEvents) log("TIMEOUT", -1, "noAvailableAndAtMax");
                    throw new SQLException("Timeout esperando conexión del pool.");
                }
            }

            // Validación: si está rota, se reemplaza
            if (!validator.isValid(physical)) {
                long id = idOf(physical);
                if (logEvents) log("INVALID", id, "replacing");
                closePhysical(physical);
                physical = newPhysicalConnection(true);
            }

            inUse.incrementAndGet();
            return proxyConnection(physical);

        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new SQLException("Interrumpido esperando conexión.", ie);
        }
    }

    /**
     * Devuelve una conexión física al pool (invocado por el proxy en close()).
     */
    void release(Connection physical) {
        long id = idOf(physical);

        try {
            // Limpieza mínima: evita que una transacción "se herede"
            if (!physical.getAutoCommit()) physical.setAutoCommit(true);

            available.offer(physical);
            metrics.returned.incrementAndGet();

            if (logEvents) log("RETURN", id, "ok");

        } catch (SQLException e) {
            if (logEvents) log("DISCARD", id, "releaseError");
            closePhysical(physical);

        } finally {
            inUse.decrementAndGet();
        }
    }

    /**
     * Cierra todas las conexiones disponibles (apagado controlado).
     */
    public void shutdown() {
        Connection c;
        while ((c = available.poll()) != null) {
            closePhysical(c);
        }
    }

    // ========= Proxy =========

    /**
     * Devuelve un proxy de Connection:
     * - close() => release() (no se cierra físicamente)
     * - otros métodos => delegación a la conexión real
     */
    private Connection proxyConnection(Connection physical) {
        InvocationHandler handler = (proxy, method, args) -> {
            if ("close".equals(method.getName())) {
                release(physical);
                return null;
            }
            try {
                return method.invoke(physical, args);
            } catch (InvocationTargetException ite) {
                throw ite.getTargetException();
            }
        };

        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                handler
        );
    }

    // ========= Log =========

    private void log(String event, long id, String note) {
        String who = Thread.currentThread().getName();
        String time = LocalTime.now().toString();

        if (id >= 0) {
            System.out.printf("%s [%s] %-7s conn#%d (%s)%n", time, who, event, id, note);
        } else {
            System.out.printf("%s [%s] %-7s (%s)%n", time, who, event, note);
        }
    }
}