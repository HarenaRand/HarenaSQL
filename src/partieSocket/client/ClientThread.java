package partieSocket.client;

import java.net.Socket;
import java.io.*;

public class ClientThread extends Thread {
    private final Socket socket;

    public ClientThread(Socket socket) { this.socket = socket; }

    public void run() {
        try {
            BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
            String line;
            while ((line = input.readLine()) != null) {
                if (line.equals("[HarenaSQL]>")) {
                    System.out.print(line + " ");
                    System.out.flush();
                } else {
                    System.out.println(line);
                }
            }
        } catch (IOException e) {
            if (!socket.isClosed()) System.err.println("Connexion terminée : " + e.getMessage());
        }
    }
}
