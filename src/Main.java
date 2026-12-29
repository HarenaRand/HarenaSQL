import java.util.Scanner;
import myobjects.query.Query;

/** Console interactive HarenaSQL. */
public class Main {
    public static void main(String[] args) {
        Query query = new Query("");
        try (Scanner scanner = new Scanner(System.in, "UTF-8")) {
            while (true) {
                System.out.print("[HarenaSQL]> ");
                if (!scanner.hasNextLine()) break;
                String line = scanner.nextLine().trim();
                if (line.equalsIgnoreCase("exit") || line.equalsIgnoreCase("quit")) break;
                if (line.isEmpty() || line.startsWith("--")) continue;
                try {
                    query.setSql(line);
                    System.out.println(query.analyse());
                } catch (Exception e) {
                    System.out.println("Erreur : " + e.getMessage());
                }
            }
        }
    }
}
