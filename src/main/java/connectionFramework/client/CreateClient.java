package connectionFramework.client;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class CreateClient {

    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 9090;
    private static final long DEFAULT_LAP_MS = 700;
    private static final long DEFAULT_DURATION_SEC = 30;

    private static final AtomicLong seq = new AtomicLong(0);

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : DEFAULT_HOST;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_PORT;
        long lapMs = args.length > 2 ? Long.parseLong(args[2]) : DEFAULT_LAP_MS;
        long durationSec = args.length > 3 ? Long.parseLong(args[3]) : DEFAULT_DURATION_SEC;

        System.out.println("CreateClient host=" + host + " port=" + port + " lapMs=" + lapMs + " duracion=" + durationSec + "s");

        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
        scheduler.scheduleAtFixedRate(() -> runCreate(host, port), 0, lapMs, TimeUnit.MILLISECONDS);

        TimeUnit.SECONDS.sleep(durationSec);
        scheduler.shutdownNow();
        scheduler.awaitTermination(3, TimeUnit.SECONDS);
        ClientIo.log("CREATE", "Fin de prueba");
    }

    private static void runCreate(String host, int port) {
        try {
            long n = seq.incrementAndGet();
            String nombre = "persona_" + n;
            String correo = "persona_" + n + "@mail.test";
            String response = ClientIo.send(host, port, "CREATE|" + nombre + "|" + correo);
            ClientIo.log("CREATE", response);
        } catch (Exception e) {
            ClientIo.log("CREATE", "ERROR|" + e.getMessage());
        }
    }
}
