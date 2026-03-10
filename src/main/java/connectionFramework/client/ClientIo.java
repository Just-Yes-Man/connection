package connectionFramework.client;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;

final class ClientIo {

    private ClientIo() {
    }

    static String send(String host, int port, String command) throws Exception {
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

    static void log(String op, String payload) {
        String thread = Thread.currentThread().getName();
        System.out.println(LocalTime.now() + " [hilo=" + thread + "] [op=" + op + "] " + payload);
    }
}
