import partieSocket.client.ClientThread;
import java.net.Socket;
import java.io.*;
import java.util.Scanner;

public class Client {
    public static void main(String[] args) throws Exception {
        try (Socket socket = new Socket(System.getProperty("harenasql.host", "192.168.88.85"), 5000);
             PrintWriter output = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
             Scanner scanner = new Scanner(System.in, "UTF-8")) {
            printBanner();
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

    private static void printBanner() {
        System.out.println(" _   _                           ____   ___  _");
        System.out.println("| | | | __ _ _ __ ___ _ __   __ _/ ___| / _ \\| |");
        System.out.println("| |_| |/ _` | '__/ _ \\ '_ \\ / _` \\___ \\| | | | |");
        System.out.println("|  _  | (_| | | |  __/ | | | (_| |___) | |_| | |___");
        System.out.println("|_| |_|\\__,_|_|  \\___|_| |_|\\__,_|____/ \\__\\_\\_____|");
        System.out.println();
        System.out.println("HarenaSQL - An educational relational database engine written in Java.");
        System.out.println("SQL-inspired queries, file-based storage, and a TCP client/server interface.");
        System.out.println("Type exit or quit to close the client.");
        System.out.println();
    }

}
