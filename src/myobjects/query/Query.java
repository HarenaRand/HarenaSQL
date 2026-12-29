package myobjects.query;

import myobjects.table.Tableau;
import myobjects.comparaison.Comparaison;
import java.util.*;
import java.lang.reflect.*;
import myobjects.database.Database;
import myobjects.dual.Dual;
import myobjects.writer.*;
import java.text.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Query {
    Database db;
    Tableau tab;
    IRead ir;
    String sql;

    public Query(String s, Database base) {
        this.sql = s;
        this.db = base;
    }

    public Query(String s) {
        this.sql = s;
    }
    
    public Query(Database db) {
        this.db = db;
    }

    public void setSql(String s) {
        this.sql = s;
    }

    public String getSql() {
        return this.sql;
    }

    public void setDb(Database db) {
        this.db = db;
    }

    public Database getDb() {
        return this.db;
    }

    public String analyse() throws Exception{
        this.sql = this.sql.trim().replaceAll(";+$", "").trim().replaceAll("\\s+"," ");
        String res = "";
        int compteur = 0;
        String[] temps3;
        //String[] temps;
        Dual[] f = new Dual[2];

        if(this.sql.contains("use ") && this.sql.split(" ").length == 2) {
            String dbname = "";
            try{dbname = this.sql.split(" ")[1];}
            catch(Exception e){return "syntaxe error near 'use'.";}
            if(!new Database().exists(dbname)) 
                return "database "+dbname+" doesn' t exist";

            setDb(new Database(dbname));
            return "database "+dbname+" selected";
        }

        if(this.db == null && !this.sql.contains("create database") && !this.sql.contains("show databases")) {
            return "no database selected";
        }
        
        if (this.sql.matches("(?i)^(update|delete)(?: .*|$)")) {
            try {
                return modifyRows();
            } catch (IllegalArgumentException e) {
                return "Erreur : " + e.getMessage();
            }
        }

        if(this.sql.contains("select") && this.sql.contains("from")) {
            this.sql = this.sql.replaceAll(", ",",");
            String temp = this.sql.replace("select ","");
            //String temp = temp.replace("from"," ");
            String[] temps = temp.split(" from ");

            if(temps.length == 1)
                return "no table selected";
            String[] temps2 = temps[1].split(" ");
            if(this.db.isthisTableExists(temps2[0])) {
                Class classe = Class.forName(this.db.getNom()+"."+temps2[0]);
                Object instance = classe.newInstance();
                ir = new IRead(instance,this.db.getNom()+"/"+instance.getClass().getSimpleName()+".data");
                Object[] os = ir.read();
                Tableau tab = new Tableau(os);
                temps = temps[0].split(",");

                if(temp.contains(" where ")) {
                    String condition = temp.split(" from ")[1].split(" where ", 2)[1]
                            .split(" order by | limite ", 2)[0].trim();
                    Object[] all = tab.getObjects();
                    Vector<Object> matches = new Vector<Object>();
                    matches.add(all[0]); // Ligne technique conservée hors de l'affichage.
                    List<List<Condition>> conditions = parseConditions(instance.getClass(), condition);
                    for (int row = 1; row < all.length; row++) {
                        if (matchesConditions(all[row], conditions)) matches.add(all[row]);
                    }
                    tab = new Tableau(matches.toArray());
                }

                if(temps[0].contentEquals("*"))
                    res = tab.getTable();

                else if(temps[0].contains("sum") || temps[0].contains("avg") || temps[0].contains("min") || 
                 temps[0].contains("max")){
                     int indice = 0;
                     temps3 = temps[0].split(" ");
                     String temps4 = temps3[0].replace("("," ").replace(")"," ").split(" ")[1];
                     for(int j = 0; j < instance.getClass().getDeclaredFields().length; j++, compteur++){
                        if(instance.getClass().getDeclaredFields()[j].getName().contentEquals(temps4) && 
                        (instance.getClass().getDeclaredFields()[j].getType().getName().contentEquals("double") ||
                        instance.getClass().getDeclaredFields()[j].getType().getName().contentEquals("int"))) {
                            compteur--;
                            indice = j;
                            break;
                        }
                    }
                    if(compteur >= instance.getClass().getDeclaredFields().length) {
                        res = "column "+temps4+" doesn' t exist or query impossibe";
                        return res;
                    } else compteur = 0;
                    
                    if(temps[0].contains("sum")) {
                        f[0] = new Dual(tab.getColonne(indice).sum().toString());
                        f[1] = new Dual(tab.getColonne(indice).sum().toString());
                    }   
                    else if(temps[0].contains("avg")) {
                        f[0] = new Dual(tab.getColonne(indice).moyenne().toString());
                        f[1] = new Dual(tab.getColonne(indice).moyenne().toString());
                    }
                    else if(temps[0].contains("max")) {
                        f[0] = new Dual(tab.getColonne(indice).max().toString());
                        f[1] = new Dual(tab.getColonne(indice).max().toString());
                    }
                    else if(temps[0].contains("min")) {
                        f[0] = new Dual(tab.getColonne(indice).min().toString());
                        f[1] = new Dual(tab.getColonne(indice).min().toString());
                    }
                    
                    tab =  new Tableau(f);
                    if(temps3.length > 1) 
                        tab.getColonne(0).setTitre(temps3[1]);

                    res = tab.getTable();    
                    return res;
                 }

                else {
                    int[] indice = new int[temps.length];
                    for(int i = 0; i < indice.length; i++) {
                        temps3 = temps[i].split(" ");
                        for(int j = 0; j < instance.getClass().getDeclaredFields().length; j++, compteur++){
                            if(instance.getClass().getDeclaredFields()[j].getName().contentEquals(temps3[0])) {
                                indice[i] = j;
                                compteur--;
                                if(temps3.length>1)
                                    tab.getColonne(j).setTitre(temps3[1]);
                            }
                        }
                        if(compteur >= instance.getClass().getDeclaredFields().length) {
                            res = "column "+temps3[0]+" doesn' t exist";
                            return res;
                        } else compteur = 0;

                    }
                    compteur = 0;
                    tab.ColumnDisplay(indice);
                    /*res = tab.getTable();
                    return res;*/
                }
    
                if(temp.contains(" limite ")) {
                    try{
                        temps3 = temp.split(" from ")[1].split("limite")[1].split(" ");
                    } catch(Exception e) {
                        return "syntaxe error on limite";
                    }
                    int init = 1;
                    int finale = 0;
                    String[] temps5 = new String[2];
                    try{
                        temps5[0] = temps3[1];
                        init = new Integer(temps5[0]).intValue();
                    } catch (Exception e) {
                        return "syntaxe problem on limite";
                    }
                    try{
                        temps5[1] = temps3[2];
                        finale = new Integer(temps5[1]).intValue();
                    } catch(Exception e) {
                        init = 1;
                        finale = new Integer(temps5[0]).intValue();
                    }

                    //System.out.println(finale);
                    tab.setLimite(init,finale);
                }

                if(temp.contains(" order by ")) {
                    try{
                        temps3 = temp.split(" from ")[1].split("order by")[1].split(" ");
                    } catch(Exception e) {
                        return "syntaxe error near 'order by'";
                    }
                    
                    String name = "";
                    boolean tf = true;
                    try{
                        for(int i = 0; i < instance.getClass().getDeclaredFields().length;i++) {
                            if(instance.getClass().getDeclaredFields()[i].getName().contentEquals(temps3[1])) {
                                name = instance.getClass().getDeclaredFields()[i].getName();
                            }
                        }
                    } catch(Exception e) {
                        return "syntaxe error in 'order by'";
                    }
                    try{
                        if(!temps3[2].contentEquals("desc") && !temps3[2].contentEquals("asc")) {
                            return "error syntaxe on 'group by', use desc or asc";
                        }
                        //System.out.println(temps3[2]);
                        if(temps3[2].contentEquals("desc")) {
                            tf = false;

                        }
                        else 
                            tf = true;
                    } catch(Exception e) {
                        tf = true;
                    }
                    Object[] sorted = java.util.Arrays.copyOfRange(tab.getObjects(), 1, tab.getObjects().length);
                    if (sorted.length > 0) ir.range(sorted,tf,name);
                    System.arraycopy(sorted, 0, tab.getObjects(), 1, sorted.length);
                }
                
                res = tab.getTable();
            } else {
                res = "table "+temps2[0]+" doesn' t exist";
            }
        } else if(this.sql.contains("create ") && (this.sql.contains(" database ") || this.sql.contains(" table "))) {
            if(this.sql.contains("create database")) {
                try{this.sql = this.sql.split("database")[1].replace(" ","");}
                catch(Exception e){ return "syntaxe error near 'create database'";}

                Database db = new Database(this.sql);
                try{db.createDatabase();}
                catch(Exception e) {return "Erreur : " + e.getMessage();}
                return "database create";
            } else if(this.sql.contains("create table")) {
                int par1 = (this.sql.length()-this.sql.replace("(", "").length());
                int par2 = (this.sql.length()-this.sql.replace(")", "").length());
                if(par1 >1 || par1==0 || par1==0 || par2>1) 
                    return "matter with '(' or ')'";
                
                String name = "";
                if(this.db == null) {
                    return "no database selected";
                }
                try{name = this.sql.split(" table ")[1].split(" ")[0];}
                catch(Exception e) {return "syntaxe error near 'create table'";}
                
                String[] colonnes = this.sql.substring(this.sql.indexOf("(")+1,this.sql.indexOf(")")).split(",");
                String[] lesFields = new String[colonnes.length];
                String[] lesNamesFields = new String[colonnes.length];
                for(int i = 0; i<colonnes.length; i++) {
                    if(!checkType(colonnes[i].trim().split(" ")[0]))
                        return "type '"+colonnes[i].trim().split(" ")[0]+"' unknown";

                    lesFields[i] = colonnes[i].trim().split(" ")[0];
                    lesNamesFields[i] = colonnes[i].trim().split(" ")[1];
                }
                try{
                    db.createTable(name,lesFields,lesNamesFields);
                } catch(Exception e) { return "Erreur : " + e.getMessage();}
                return "table create";
            }
        } else if(this.sql.contains("show ") && (this.sql.contains(" databases") || this.sql.contains(" tables"))) {
            String titre = "";
            if(this.sql.contains("show databases")) {
                new java.io.File("db.db").createNewFile();
                ir = new IRead(new Dual("Dual"),"db.db");
                titre = "databases";
                
            } else if(this.sql.contains("show tables")) {
                if(this.db == null) 
                    return "no database selected";
                
                ir = new IRead(new Dual("Dual"),this.db.getNom()+"/"+this.db.getNom()+".tb");
                titre = "tables";
            }
            //f = (Dual[])ir.read();
            try {
                Object[] rows = ir.read();
                if (rows.length == 0) return "0 rows";
                tab = new Tableau(rows);
            }
            catch(Exception e){return "no result.";}
            tab.displayAll();
            tab.getColonne(0).setTitre(titre);
            res = tab.getTable();
        } else if(this.sql.contains("insert into ") && this.sql.contains("values")) {
            if(this.db == null) return "no database selected";
            int par1 = (this.sql.length()-this.sql.replace("(", "").length());
            int par2 = (this.sql.length()-this.sql.replace(")", "").length());
            if(par1 >1 || par1==0 || par2==0 || par2>1) 
                return "matter with '(' or ')'";
            
            this.sql = this.sql.replace("values(","values (");
            String name = "";
            try{name = this.sql.split("into ")[1].split(" ")[0];}
            catch(Exception e){return "syntaxe error near 'insert into'";}

            if(!this.db.isthisTableExists(name)) return "table "+name+" doesn 't exist";
            Class classe = Class.forName(this.db.getNom()+"."+name);
            Object instance = classe.newInstance();
            
            String[] colonnes = this.sql.substring(this.sql.indexOf("(")+1,this.sql.indexOf(")")).split(",");
            
            if(colonnes.length != instance.getClass().getDeclaredFields().length) 
                return "error values "+colonnes.length+" != number of column";
            String val = "";
            for(String s : colonnes)
                val += s+"#!#";
            ir = new IRead(instance,this.db.getNom()+"/"+instance.getClass().getSimpleName()+".data");
            IWrite iw = new IWrite(this.db.getNom()+"/"+instance.getClass().getSimpleName()+".data");
            try{iw.InsertObject(ir.instancier(instance,val));}
            catch(Exception e) {return "types doesn't match";}
            res = "1 line insert";
        } else res = "syntaxe unknown";
        return res;
    }

    /** UPDATE and DELETE reuse the same equality filters as SELECT. */
    private String modifyRows() throws Exception {
        boolean update = sql.regionMatches(true, 0, "update", 0, 6);
        String syntax = update ? "update <table> set <column>=<value> [where <condition>]"
                               : "delete from <table> [where <condition>]";
        Pattern pattern = Pattern.compile(update
                ? "(?i)^update ([A-Za-z][A-Za-z0-9_]*) set (.+)$"
                : "(?i)^delete from ([A-Za-z][A-Za-z0-9_]*)(?: where (.*))?$");
        Matcher statement = pattern.matcher(sql);
        if (!statement.matches()) throw new IllegalArgumentException("Expected: " + syntax);
        String name = statement.group(1);
        if (!db.isthisTableExists(name)) return "table " + name + " doesn't exist";
        Class<?> type = Class.forName(db.getNom() + "." + name);
        String condition;
        Map<Field, Object> assignments = new LinkedHashMap<Field, Object>();
        if (update) {
            String[] parts = statement.group(2).split("(?i) where(?: |$)", 2);
            condition = parts.length == 2 ? parts[1] : null;
            for (String assignment : parts[0].split(",", -1)) {
                String[] pair = assignment.trim().split("=", 2);
                if (pair.length != 2) throw new IllegalArgumentException("Expected: " + syntax);
                Field field = column(type, pair[0].trim());
                if (assignments.containsKey(field))
                    throw new IllegalArgumentException("Duplicate column: " + field.getName());
                assignments.put(field, parseValue(field, pair[1].trim()));
            }
        } else {
            condition = statement.group(2);
        }
        // Validate all assignments and predicates before touching any records.
        List<List<Condition>> conditions = parseConditions(type, condition);
        String path = db.getNom() + "/" + name + ".data";
        Object[] rows = new IRead(type.newInstance(), path).read();
        if (rows.length == 0) throw new IllegalArgumentException("Missing internal table record");
        List<Object> result = new ArrayList<Object>();
        result.add(rows[0]); // Never update or delete the internal record.
        int affected = 0;
        for (int i = 1; i < rows.length; i++) {
            if (matchesConditions(rows[i], conditions)) {
                affected++;
                if (!update) continue;
                for (Map.Entry<Field, Object> assignment : assignments.entrySet())
                    assignment.getKey().set(rows[i], assignment.getValue());
            }
            result.add(rows[i]);
        }
        if (affected > 0) new IWrite(path).replaceObjects(result.toArray());
        return affected + (affected == 1 ? " row " : " rows ") + (update ? "updated" : "deleted");
    }

    private Field column(Class<?> type, String name) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) {
            throw new IllegalArgumentException("Unknown column: " + name);
        }
    }

    private Object parseValue(Field field, String value) {
        if (value.isEmpty() || value.contains("#!#"))
            throw new IllegalArgumentException("Invalid value for column: " + field.getName());
        try {
            Class<?> type = field.getType();
            if (type == String.class) {
                if (value.equals("null")) throw new IllegalArgumentException("Invalid string value");
                return value;
            }
            if (type == int.class) return Integer.valueOf(value);
            if (type == double.class) {
                double number = Double.parseDouble(value);
                if (Double.isNaN(number) || Double.isInfinite(number))
                    throw new IllegalArgumentException("Invalid number");
                return number;
            }
            if (type == Date.class) {
                SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd");
                format.setLenient(false);
                if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
                    throw new IllegalArgumentException("Expected YYYY-MM-DD");
                return format.parse(value);
            }
        } catch (IllegalArgumentException | ParseException e) {
            throw new IllegalArgumentException("Invalid value for column: " + field.getName());
        }
        throw new IllegalArgumentException("Unsupported column type: " + field.getName());
    }

    private List<List<Condition>> parseConditions(Class<?> type, String condition) {
        List<List<Condition>> alternatives = new ArrayList<List<Condition>>();
        if (condition == null) return alternatives;
        if (condition.trim().isEmpty()) throw new IllegalArgumentException("Expected condition after where");
        for (String alternative : condition.trim().split("(?i)\\s+or(?:\\s+|$)", -1)) {
            List<Condition> conjunction = new ArrayList<Condition>();
            for (String term : alternative.split("(?i)\\s+and(?:\\s+|$)", -1)) {
                String[] pair = term.trim().split("=", 2);
                if (pair.length != 2) throw new IllegalArgumentException("Expected column=value in where");
                Field field = column(type, pair[0].trim());
                conjunction.add(new Condition(field, parseValue(field, pair[1].trim())));
            }
            alternatives.add(conjunction);
        }
        return alternatives;
    }

    private boolean matchesConditions(Object row, List<List<Condition>> alternatives) throws Exception {
        if (alternatives.isEmpty()) return true;
        for (List<Condition> conjunction : alternatives) {
            boolean matches = true;
            for (Condition condition : conjunction) {
                Object actual = condition.field.get(row);
                Object expected = condition.value;
                if (actual instanceof String) matches &= ((String) actual).equalsIgnoreCase((String) expected);
                else if (actual instanceof Number)
                    matches &= ((Number) actual).doubleValue() == ((Number) expected).doubleValue();
                else matches &= Objects.equals(actual, expected);
            }
            if (matches) return true;
        }
        return false;
    }

    private static class Condition {
        final Field field;
        final Object value;

        Condition(Field field, Object value) {
            this.field = field;
            this.value = value;
        }
    }

    public boolean checkType(String s) {
        if(s.contentEquals("int"))
            return true;
        if(s.contentEquals("double"))
            return true;
        if(s.contentEquals("String"))
            return true;
        if(s.contentEquals("Date"))
            return true;
        
        return false;
    } 

    public Object[] removeDuplicate(Object[] objs1) {
        Vector v = new Vector();
        for(int i = 0; i<objs1.length; i++) {
            v.add(objs1[i]);
            //System.out.println(v.get(i));
        }
        
        for(int i = 0; i<v.size()-1;i++) {
            for(int j = i+1 ;j<v.size();j++) {
                if(i!=j && new Comparaison().deepEquals(v.get(i),v.get(j))) {
                    v.remove(j);
                    j--;
                }
            }
        }
        return v.toArray();
    }

    public Object[] find(String champ ,String valeur,Object[] objs) throws Exception{
        IRead rd = new IRead();
        SimpleDateFormat formater = new SimpleDateFormat("20yy-MM-dd");
        Vector v = new Vector();
        int indice = 0;
        Field[] fields = objs[0].getClass().getDeclaredFields();
        int compteur = 0;
        for(int i = 0; i<fields.length; i++,compteur++) {
            if(fields[i].getName().contentEquals(champ)) {
                indice = i;
                compteur--;
                break;
            }
        }
        if(compteur >= fields.length) throw new Exception("l' attribut n' existe pas");
        for(int i = 0; i<objs.length; i++) {
            if(fields[indice].getType().getName().contentEquals("java.util.Date") && 
             formater.format((Date)rd.getValueOfField(objs[i])[indice]).compareTo(valeur) == 0)
                v.add(objs[i]);
                
            else if(fields[indice].getType().getName().contentEquals("int") && 
            new Integer(rd.getValueOfField(objs[i])[indice].toString()).intValue() == new Integer(valeur).intValue())
                v.add(objs[i]);

            else if(fields[indice].getType().getName().contentEquals("double") &&
            new Double(rd.getValueOfField(objs[i])[indice].toString()).doubleValue() == new Double(valeur).doubleValue())
                v.add(objs[i]);

            else if(fields[indice].getType().getName().contentEquals("java.lang.String") && 
            rd.getValueOfField(objs[i])[indice].toString().toLowerCase().contentEquals(valeur.toLowerCase()))
                v.add(objs[i]);
        }
        /*for(int i = 0; i<v.size()-1; i++) {
            for(int j = i+1; j<v.size(); j++) {
                if(v.get(i) == v.get(j))
            }
        }*/
        Object[] tab = v.toArray();
        return tab;
    }
}