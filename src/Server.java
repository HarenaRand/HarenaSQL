import partieSocket.server.ServerThread;
import java.net.InetAddress;
import java.net.ServerSocket;

public class Server {
    public static void main(String[] args) throws Exception {
        try (ServerSocket server = new ServerSocket(5000, 50, InetAddress.getByName("127.0.0.1"))) {
            System.out.println("HarenaSQL : serveur sur 127.0.0.1:5000");
            while (true) new ServerThread(server.accept()).start();
        }
    }
}
