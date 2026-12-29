package partieSocket.server;

import java.net.Socket;
import java.io.*;
import myobjects.query.Query;

public class ServerThread extends Thread {
    private static final Object DATABASE_LOCK = new Object();
    private final Socket socket;
    private final Query query = new Query("");

    public ServerThread(Socket socket) {
        this.socket = socket;
    }

    public void run() {
        try (Socket connection = socket;
             BufferedReader input = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"));
             PrintWriter output = new PrintWriter(new OutputStreamWriter(connection.getOutputStream(), "UTF-8"), true)) {
            output.println("[HarenaSQL]>");
            String line;
            while ((line = input.readLine()) != null) {
                if (line.trim().equalsIgnoreCase("exit") || line.trim().equalsIgnoreCase("quit")) break;
                if (line.trim().isEmpty()) continue;
                try {
                    synchronized (DATABASE_LOCK) {
                        query.setSql(line);
                        output.println(query.analyse());
                    }
                } catch (Exception e) {
                    output.println("Erreur : " + e.getMessage());
                }
                output.println("[HarenaSQL]>");
            }
        } catch (IOException e) {
            System.err.println("Connexion terminée : " + e.getMessage());
        }
    }
}
