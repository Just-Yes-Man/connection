package connectionFramework.client;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class CrudLapClient {

    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 9090;

    private static final long DEFAULT_CREATE_LAP_MS = 700;
    private static final long DEFAULT_READ_LAP_MS = 900;
    private static final long DEFAULT_UPDATE_LAP_MS = 1200;
    private static final long DEFAULT_DELETE_LAP_MS = 1500;
    private static final long DEFAULT_DURATION_SEC = 30;

    private static final AtomicLong idSeq = new AtomicLong(0);
    private static final AtomicLong lastId = new AtomicLong(-1);

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : DEFAULT_HOST;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_PORT;

        long createLapMs = args.length > 2 ? Long.parseLong(args[2]) : DEFAULT_CREATE_LAP_MS;
        long readLapMs = args.length > 3 ? Long.parseLong(args[3]) : DEFAULT_READ_LAP_MS;
        long updateLapMs = args.length > 4 ? Long.parseLong(args[4]) : DEFAULT_UPDATE_LAP_MS;
        long deleteLapMs = args.length > 5 ? Long.parseLong(args[5]) : DEFAULT_DELETE_LAP_MS;
        long durationSec = args.length > 6 ? Long.parseLong(args[6]) : DEFAULT_DURATION_SEC;

        System.out.println("Cliente de prueba por lapsos");
        System.out.println("host=" + host + " port=" + port);
        System.out.println("laps(ms): CREATE=" + createLapMs + " READ=" + readLapMs
                + " UPDATE=" + updateLapMs + " DELETE=" + deleteLapMs);
        System.out.println("duracion(seg)=" + durationSec);

        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4);

        scheduler.scheduleAtFixedRate(() -> runCreate(host, port), 0, createLapMs, TimeUnit.MILLISECONDS);
        scheduler.scheduleAtFixedRate(() -> runRead(host, port), 200, readLapMs, TimeUnit.MILLISECONDS);
        scheduler.scheduleAtFixedRate(() -> runUpdate(host, port), 400, updateLapMs, TimeUnit.MILLISECONDS);
        scheduler.scheduleAtFixedRate(() -> runDelete(host, port), 600, deleteLapMs, TimeUnit.MILLISECONDS);

        TimeUnit.SECONDS.sleep(durationSec);

        scheduler.shutdownNow();
        scheduler.awaitTermination(3, TimeUnit.SECONDS);
        System.out.println(ts() + " [CLIENT] Fin de prueba por lapsos");
    }

    private static void runCreate(String host, int port) {
        try {
            long n = idSeq.incrementAndGet();
            String nombre = "persona_" + n;
            String correo = "persona_" + n + "@mail.test";
            String response = send(host, port, "CREATE|" + nombre + "|" + correo);
            Long createdId = parseId(response);
            if (createdId != null && createdId > 0) {
                lastId.set(createdId);
            }
            log("CREATE", response);
        } catch (Exception e) {
            log("CREATE", "ERROR|" + e.getMessage());
        }
    }

    private static void runRead(String host, int port) {
        try {
            long id = lastId.get();
            String cmd = id > 0 ? "READ|" + id : "READ_ALL";
            String response = send(host, port, cmd);
            log("READ", response);
        } catch (Exception e) {
            log("READ", "ERROR|" + e.getMessage());
        }
    }

    private static void runUpdate(String host, int port) {
        try {
            long id = lastId.get();
            if (id <= 0) {
                log("UPDATE", "SKIP|sin id disponible");
                return;
            }

            String nombre = "persona_upd_" + id;
            String correo = "persona_upd_" + id + "@mail.test";
            String response = send(host, port, "UPDATE|" + id + "|" + nombre + "|" + correo);
            log("UPDATE", response);
        } catch (Exception e) {
            log("UPDATE", "ERROR|" + e.getMessage());
        }
    }

    private static void runDelete(String host, int port) {
        try {
            long id = lastId.getAndSet(-1);
            if (id <= 0) {
                log("DELETE", "SKIP|sin id disponible");
                return;
            }

            String response = send(host, port, "DELETE|" + id);
            log("DELETE", response);
        } catch (Exception e) {
            log("DELETE", "ERROR|" + e.getMessage());
        }
    }

    private static String send(String host, int port, String command) throws Exception {
        try (Socket socket = new Socket(host, port);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {

            String hello = in.readLine();
            if (hello == null) throw new IllegalStateException("No hubo saludo del servidor");

            out.println(command);
            String response = in.readLine();
            out.println("EXIT");
            in.readLine();

            if (response == null) return "ERROR|sin respuesta";
            return response;
        }
    }

    private static Long parseId(String response) {
        if (response == null) return null;
        int idx = response.indexOf("id=");
        if (idx < 0) return null;

        String tail = response.substring(idx + 3).trim();
        int end = tail.indexOf('|');
        String num = end >= 0 ? tail.substring(0, end) : tail;

        try {
            return Long.parseLong(num);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void log(String op, String response) {
        String thread = Thread.currentThread().getName();
        System.out.println(ts() + " [hilo=" + thread + "] [op=" + op + "] " + response);
    }

    private static String ts() {
        return LocalTime.now().toString();
    }
}
