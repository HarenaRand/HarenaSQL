import myobjects.query.Query;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Tests sur une base fictive, dans un répertoire temporaire. */
public class IntegrationTest {
    private static int checks;

    private static String run(Query query, String sql) throws Exception {
        query.setSql(sql);
        return query.analyse();
    }

    private static void expect(Query query, String sql, String... expected) throws Exception {
        String result = run(query, sql);
        for (String part : expected) {
            if (!result.contains(part)) throw new AssertionError(sql + " : " + result);
        }
        checks++;
    }

    private static void absent(Query query, String sql, String unwanted) throws Exception {
        String result = run(query, sql);
        if (result.contains(unwanted)) throw new AssertionError(sql + " : " + result);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        Query query = new Query("");
        if (args.length > 0 && args[0].equals("persist")) {
            expect(query, "use verification", "selected");
            expect(query, "select * from Produit", "Clavier", "Ecran", "3 rows");
            System.out.println("Persistance : OK");
            return;
        }
        expect(query, "show databases", "0 row");
        expect(query, "use inconnue", "doesn");
        expect(query, "create database verification", "database create");
        expect(query, "use verification", "selected");
        expect(query, "show tables", "0 row");
        expect(query, "create table Produit (String nom, double prix, int stock, Date ajout)", "table create");
        if (!Files.isRegularFile(Paths.get("db.db"))
                || !Files.isRegularFile(Paths.get("verification/verification.tb"))
                || Files.exists(Paths.get("db.database"))
                || Files.exists(Paths.get("verification/verification.table")))
            throw new AssertionError("Extensions des catalogues incorrectes");
        checks++;
        expect(query, "select * from Produit", "0 row");
        expect(query, "insert into Produit values (Clavier,49.90,12,2026-01-10)", "1 line insert");
        expect(query, "insert into Produit values (Souris,19.50,25,2026-01-11)", "1 line insert");
        expect(query, "insert into Produit values (Ecran,179.99,7,2026-01-12)", "1 line insert");
        expect(query, "show databases", "verification");
        expect(query, "show tables", "Produit");
        expect(query, "select * from Produit;", "Clavier", "Souris", "Ecran", "3 rows");
        expect(query, "select nom article,prix from Produit", "article", "49.9");
        expect(query, "select * from Produit where stock=12 or stock=7", "Clavier", "Ecran", "2 rows");
        expect(query, "select * from Produit where stock=12 and nom=Clavier", "1 row");
        expect(query, "select * from Produit where stock=12 and nom=Ecran", "0 row");
        expect(query, "select * from Produit where stock=999", "0 row");
        expect(query, "select * from Produit where ajout=2026-01-11", "Souris", "1 row");
        expect(query, "select * from Produit limite 2 2", "Souris", "1 row");
        absent(query, "select * from Produit limite 1 2", "Ecran");
        expect(query, "select sum(prix) total from Produit", "249.39");
        expect(query, "select avg(prix) moyenne from Produit", "83.13");
        expect(query, "select avg(stock) moyenne from Produit", "14.666");
        expect(query, "select min(prix) minimum from Produit", "19.5");
        expect(query, "select max(prix) maximum from Produit", "179.99");
        expect(query, "select * from Produit where stock=999", "0 row");
        for (String direction : new String[] {"asc", "desc"}) {
            String result = run(query, "select nom,prix from Produit order by prix " + direction);
            if ((result.indexOf("Souris") < result.indexOf("Ecran")) != direction.equals("asc"))
                throw new AssertionError("Tri " + direction + " : " + result);
            if (!result.contains("3 rows")) throw new AssertionError(result);
            checks++;
        }
        expect(query, "insert into Produit values (Invalide,abc,1,2026-01-10)", "types doesn't match");
        expect(query, "select * from Produit", "3 rows");
        expect(query, "create database ../ailleurs", "Erreur");
        expect(query, "create table Invalide (String nom,String nom)", "Erreur");
        expect(query, "create table Produit (String nom)", "Erreur");
        System.out.println(checks + " vérifications : OK");
    }
}
