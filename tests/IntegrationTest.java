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

    private static void rejectWithoutChanges(Query query, String sql) throws Exception {
        byte[] before = Files.readAllBytes(Paths.get("verification/Mutation.data"));
        expect(query, sql, "Erreur");
        if (!java.util.Arrays.equals(before, Files.readAllBytes(Paths.get("verification/Mutation.data"))))
            throw new AssertionError("Invalid statement changed stored data: " + sql);
        checks++;
    }

    private static void testMutations(Query query) throws Exception {
        expect(query, "create table Mutation (int id,String nom,double prix,int stock,Date ajout)", "table create");
        expect(query, "insert into Mutation values (1,Clavier,49.90,12,2026-01-10)", "1 line insert");
        expect(query, "insert into Mutation values (2,Souris,19.50,25,2026-01-11)", "1 line insert");
        expect(query, "insert into Mutation values (3,Ecran,179.99,7,2026-01-12)", "1 line insert");
        String sentinel = Files.readAllLines(Paths.get("verification/Mutation.data")).get(0);
        expect(query, "UPDATE Mutation SET nom=Keyboard, prix=45.75,stock=13,ajout=2026-02-28 WHERE id=1;", "1 row updated");
        expect(query, "select * from Mutation where id=1", "Keyboard", "45.75", "13", "1 row");
        expect(query, "select nom from Mutation where ajout=2026-02-28", "Keyboard", "1 row");
        expect(query, "select * from Mutation where id=2", "Souris", "19.5", "25");
        expect(query, "update Mutation set stock=9 where id=2 or id=3 and stock=7", "2 rows updated");
        expect(query, "select * from Mutation where stock=9", "Souris", "Ecran", "2 rows");
        expect(query, "update Mutation set stock=1 where id=999", "0 rows updated");
        expect(query, "DELETE FROM Mutation WHERE id=2 AND stock=9", "1 row deleted");
        absent(query, "select * from Mutation", "Souris");
        expect(query, "select * from Mutation", "Keyboard", "Ecran", "2 rows");
        expect(query, "delete from Mutation where id=999", "0 rows deleted");
        for (String sql : new String[] {
            "update Mutation", "update Mutation set", "update Mutation set stock=",
            "update Mutation set stock=2,", "update Mutation set stock=2,stock=3",
            "update Mutation set absent=2", "update Mutation set stock=abc",
            "update Mutation set prix=NaN", "update Mutation set prix=Infinity",
            "update Mutation set nom=#!#", "update Mutation set ajout=2026-02-30",
            "update Mutation set ajout=2026-02-28junk", "update Mutation set ajout=2026-2-1",
            "update Mutation set stock=2 where", "update Mutation set stock=2 where id=999 and absent=1",
            "update Mutation set stock=2 where id=1 and", "delete Mutation",
            "delete from Mutation where", "delete from Mutation where id=",
            "delete from Mutation where id=abc", "delete from Mutation where id=1 or",
            "delete from Mutation where id=999 and absent=1", "delete from Mutation trailing"
        }) rejectWithoutChanges(query, sql);
        expect(query, "update Unknown set id=1", "doesn't exist");
        expect(query, "delete from Unknown", "doesn't exist");
        expect(query, "update Mutation set nom=select from values where id=1", "1 row updated");
        expect(query, "select nom from Mutation where id=1", "select from values");
        expect(query, "update Mutation set stock=4", "2 rows updated");
        expect(query, "select * from Mutation where stock=4", "2 rows");
        expect(query, "delete from Mutation", "2 rows deleted");
        expect(query, "select * from Mutation", "0 row");
        expect(query, "update Mutation set stock=5", "0 rows updated");
        expect(query, "delete from Mutation", "0 rows deleted");
        rejectWithoutChanges(query, "delete from Mutation where absent=1");
        rejectWithoutChanges(query, "update Mutation set absent=1");
        if (Files.readAllLines(Paths.get("verification/Mutation.data")).size() != 1
                || !Files.readAllLines(Paths.get("verification/Mutation.data")).get(0).equals(sentinel))
            throw new AssertionError("Internal record was modified or deleted");
        checks++;
        expect(query, "insert into Mutation values (4,Retour,9.5,3,2026-03-01)", "1 line insert");
        expect(query, "update Mutation set nom=Persisted,prix=8.25 where id=4", "1 row updated");
        expect(query, "select * from Mutation", "Persisted", "8.25", "1 row");
        // A later malformed record must prevent any partial rewrite of the table.
        byte[] clean = Files.readAllBytes(Paths.get("verification/Mutation.data"));
        try {
            Files.write(Paths.get("verification/Mutation.data"), "broken#!#\n".getBytes("UTF-8"),
                    java.nio.file.StandardOpenOption.APPEND);
            rejectWithoutChanges(query, "update Mutation set stock=1");
            rejectWithoutChanges(query, "delete from Mutation");
        } finally {
            Files.write(Paths.get("verification/Mutation.data"), clean);
        }
    }

    public static void main(String[] args) throws Exception {
        Query query = new Query("");
        if (args.length > 0 && args[0].equals("persist")) {
            expect(query, "use verification", "selected");
            expect(query, "select * from Produit", "Clavier", "Ecran", "3 rows");
            expect(query, "select * from Mutation", "Persisted", "8.25", "1 row");
            absent(query, "select * from Mutation", "Ecran");
            System.out.println("Persistance : OK");
            return;
        }
        expect(query, "update Mutation set stock=1", "no database selected");
        expect(query, "delete from Mutation", "no database selected");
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
        testMutations(query);
        System.out.println(checks + " vérifications : OK");
    }
}
