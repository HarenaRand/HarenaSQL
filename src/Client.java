import partieSocket.client.ClientThread;
import java.net.Socket;
import java.io.*;
import java.util.Scanner;

public class Client {
    public static void main(String[] args) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", 5000);
             PrintWriter output = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
             Scanner scanner = new Scanner(System.in, "UTF-8")) {
            ClientThread reader = new ClientThread(socket);
            reader.start();
            while (scanner.hasNextLine()) {
                String line = scanner.nextLine();
                output.println(line);
                if (line.trim().equalsIgnoreCase("exit") || line.trim().equalsIgnoreCase("quit")) {
                    reader.join(2000);
                    break;
                }
            }
            socket.shutdownOutput();
            reader.join(2000);
        }
    }
}
