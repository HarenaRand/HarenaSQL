package myobjects.database;

import myobjects.table.Tableau;
import myobjects.writer.*;
import myobjects.dual.Dual;
import myobjects.classcreator.*;
import java.nio.file.*;
import java.io.*;

public class Database {
    String nom;
    Tableau[] tableaux;
    IWrite iw;

    public Database(String n){
        this.nom = n;
    }

    public Database() {
        this.nom = null;
    }

    public void createDatabase() throws Exception{
        ClassCreator.validateIdentifier(this.nom);
        if(exists(this.nom)) throw new Exception("la base existe");
        Path path = Paths.get(this.nom);
        Files.createDirectory(path);
        Files.createFile(path.resolve(this.nom + ".table"));
        this.iw = new IWrite("db.database");
        //if(!new File("db.database").exists()){
            //System.out.println(new File("db.database").exists());
        //}
        iw.write(this.nom+"#!#");
    }

    public void setNom(String s){
        this.nom = s;
    }

    public String getNom() {
        return this.nom;
    }

    public boolean exists(String n) throws Exception{
        File file = new File("db.database");
        file.createNewFile();
        IRead ir = new IRead(new Dual("Dual"),"db.database");
        Object[] os = ir.read();
        for(int i = 0; i < os.length; i++) {
            if(((Dual)os[i]).getResultat().contentEquals(n)) {
                return true;
            }
        }
        return false;
    }

    public boolean isthisTableExists(String name) throws Exception{
        IRead ir = new IRead(new Dual("Dual"),this.nom+"/"+this.nom+".table");
        Object[] os = ir.read();
        for(int i = 0; i < os.length; i++) {
            if(((Dual)os[i]).getResultat().contentEquals(name)) {
                return true;
            }
        }
        return false;
    }

    public void createTable(String n, String[] field, String[] fieldsName) throws Exception{
        ClassCreator.validateIdentifier(this.nom);
        ClassCreator.validateIdentifier(n);
        File fichier = new File(this.nom+"/"+n+".class");
        if (fichier.exists()) throw new Exception("La table existe déjà");
        new ClassCreator().createClass(this.nom,n,field,fieldsName);
        this.iw = new IWrite(this.nom+"/"+n+".data");
        StringBuilder defaults = new StringBuilder();
        for (String type : field)
            defaults.append(type.equals("Date") ? "1970-01-01" : "0").append("#!#");
        iw.write(defaults.toString());
        this.iw = new IWrite(this.nom+"/"+this.nom+".table");
        iw.write(n+"#!#");
    }
}
