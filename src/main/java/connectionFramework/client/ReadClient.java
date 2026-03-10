package connectionFramework.client;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class ReadClient {

    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 9090;
    private static final long DEFAULT_LAP_MS = 900;
    private static final long DEFAULT_DURATION_SEC = 30;

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : DEFAULT_HOST;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_PORT;
        long id = args.length > 2 ? Long.parseLong(args[2]) : -1;
        long lapMs = args.length > 3 ? Long.parseLong(args[3]) : DEFAULT_LAP_MS;
        long durationSec = args.length > 4 ? Long.parseLong(args[4]) : DEFAULT_DURATION_SEC;

        String mode = id > 0 ? "READ|" + id : "READ_ALL";
        System.out.println("ReadClient host=" + host + " port=" + port + " cmd=" + mode + " lapMs=" + lapMs + " duracion=" + durationSec + "s");

        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
        scheduler.scheduleAtFixedRate(() -> runRead(host, port, id), 0, lapMs, TimeUnit.MILLISECONDS);

        TimeUnit.SECONDS.sleep(durationSec);
        scheduler.shutdownNow();
        scheduler.awaitTermination(3, TimeUnit.SECONDS);
        ClientIo.log("READ", "Fin de prueba");
    }

    private static void runRead(String host, int port, long id) {
        try {
            String command = id > 0 ? "READ|" + id : "READ_ALL";
            String response = ClientIo.send(host, port, command);
            ClientIo.log("READ", response);
        } catch (Exception e) {
            ClientIo.log("READ", "ERROR|" + e.getMessage());
        }
    }
}
