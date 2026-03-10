package connectionFramework.server;

import connectionFramework.config.DbPoolConfig;
import connectionFramework.pool.ConnectionPool;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CrudSocketServer {

    private static final int DEFAULT_PORT = 9090;

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;

        DbPoolConfig cfg = DbPoolConfig.builder()
                .jdbcUrl("jdbc:postgresql://localhost:5432/escuela")
                .user("admin")
                .password("12345")
                .minSize(2)
                .maxSize(30)
                .acquireTimeout(Duration.ofSeconds(3))
                .validationTimeout(Duration.ofSeconds(2))
                .build();

        ConnectionPool pool = ConnectionPool.init(cfg);
        CrudService service = new CrudService(pool);
        try {
            service.initSchema();
        } catch (SQLException e) {
            System.out.println("WARN: No se pudo crear/verificar tabla personas: " + e.getMessage());
            System.out.println("WARN: Si la tabla no existe, crea manualmente antes de usar CRUD.");
        }

        ExecutorService workers = Executors.newFixedThreadPool(32);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            workers.shutdownNow();
            pool.shutdown();
        }));

        try (ServerSocket server = new ServerSocket(port)) {
            System.out.println("Servidor CRUD escuchando en puerto " + port);
            System.out.println("Protocolo: CREATE|nombre|correo | READ|id | READ_ALL | UPDATE|id|nombre|correo | DELETE|id | EXIT");

            while (true) {
                Socket client = server.accept();
                workers.submit(() -> handleClient(client, service));
            }
        }
    }

    private static void handleClient(Socket socket, CrudService service) {
        String clientIp = socket.getInetAddress().getHostAddress();

        try (socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {

            out.println("OK|Conectado al servidor CRUD");

            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) {
                    out.println("ERROR|Comando vacío");
                    continue;
                }

                String response = process(line, service, clientIp);
                out.println(response);

                if ("BYE".equals(response)) {
                    break;
                }
            }
        } catch (Exception e) {
            log(clientIp, "INTERNAL", "ERROR " + e.getMessage());
        }
    }

    private static String process(String line, CrudService service, String clientIp) {
        String[] parts = line.split("\\|", -1);
        String op = parts[0].trim().toUpperCase();
        log(clientIp, op, "request=" + line);

        try {
            return switch (op) {
                case "CREATE" -> {
                    if (parts.length < 3) yield "ERROR|Uso: CREATE|nombre|correo";
                    long id = service.create(parts[1].trim(), parts[2].trim());
                    yield "OK|id=" + id;
                }
                case "READ" -> {
                    if (parts.length < 2) yield "ERROR|Uso: READ|id";
                    long id = Long.parseLong(parts[1].trim());
                    yield "OK|" + service.read(id);
                }
                case "READ_ALL" -> {
                    List<String> rows = service.readAll();
                    if (rows.isEmpty()) yield "OK|EMPTY";
                    yield "OK|" + String.join(";", rows);
                }
                case "UPDATE" -> {
                    if (parts.length < 4) yield "ERROR|Uso: UPDATE|id|nombre|correo";
                    long id = Long.parseLong(parts[1].trim());
                    int updated = service.update(id, parts[2].trim(), parts[3].trim());
                    yield "OK|updated=" + updated;
                }
                case "DELETE" -> {
                    if (parts.length < 2) yield "ERROR|Uso: DELETE|id";
                    long id = Long.parseLong(parts[1].trim());
                    int deleted = service.delete(id);
                    yield "OK|deleted=" + deleted;
                }
                case "EXIT" -> "BYE";
                default -> "ERROR|Operación no soportada";
            };
        } catch (NumberFormatException nfe) {
            return "ERROR|Formato numérico inválido";
        } catch (SQLException sqle) {
            return "ERROR|SQL " + sqle.getMessage();
        } catch (Exception e) {
            return "ERROR|" + e.getMessage();
        }
    }

    private static void log(String ip, String operation, String details) {
        String thread = Thread.currentThread().getName();
        String time = LocalTime.now().toString();
        System.out.printf("%s [ip=%s] [hilo=%s] [op=%s] %s%n", time, ip, thread, operation, details);
    }
}
