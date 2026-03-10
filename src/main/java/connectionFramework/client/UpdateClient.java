package connectionFramework.client;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class UpdateClient {

    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 9090;
    private static final long DEFAULT_LAP_MS = 1200;
    private static final long DEFAULT_DURATION_SEC = 30;

    private static final AtomicLong seq = new AtomicLong(0);

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : DEFAULT_HOST;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_PORT;
        long id = args.length > 2 ? Long.parseLong(args[2]) : -1;
        long lapMs = args.length > 3 ? Long.parseLong(args[3]) : DEFAULT_LAP_MS;
        long durationSec = args.length > 4 ? Long.parseLong(args[4]) : DEFAULT_DURATION_SEC;

        System.out.println("UpdateClient host=" + host + " port=" + port + " id=" + id + " lapMs=" + lapMs + " duracion=" + durationSec + "s");

        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
        scheduler.scheduleAtFixedRate(() -> runUpdate(host, port, id), 0, lapMs, TimeUnit.MILLISECONDS);

        TimeUnit.SECONDS.sleep(durationSec);
        scheduler.shutdownNow();
        scheduler.awaitTermination(3, TimeUnit.SECONDS);
        ClientIo.log("UPDATE", "Fin de prueba");
    }

    private static void runUpdate(String host, int port, long id) {
        try {
            if (id <= 0) {
                ClientIo.log("UPDATE", "SKIP|pasa un id > 0 como argumento");
                return;
            }

            long n = seq.incrementAndGet();
            String nombre = "persona_upd_" + id + "_" + n;
            String correo = "persona_upd_" + id + "_" + n + "@mail.test";
            String command = "UPDATE|" + id + "|" + nombre + "|" + correo;
            String response = ClientIo.send(host, port, command);
            ClientIo.log("UPDATE", response);
        } catch (Exception e) {
            ClientIo.log("UPDATE", "ERROR|" + e.getMessage());
        }
    }
}
