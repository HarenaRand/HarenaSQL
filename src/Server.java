import partieSocket.server.ServerThread;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

public class Server {
    public static void main(String[] args) throws Exception {
        try (ServerSocket server = new ServerSocket(5000, 50, InetAddress.getByName(System.getProperty("harenasql.host", "192.168.88.85")))) {
            System.out.println("HarenaSQL : serveur sur " + server.getInetAddress().getHostAddress() + ":5000");
            while (true) {
                Socket client = server.accept();
                System.out.println("Client connected: " + client.getInetAddress().getHostAddress());
                new ServerThread(client).start();
            }
        }
    }
}
