package myobjects.writer;

import java.io.*;
import java.util.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.text.*;

public class IRead{
    File file;
    //int[] indices;
    Object object2;

    public IRead(Object o){
        this.file = new File(o.getClass().getSimpleName()+".data");
        this.object2 = o;
    }

    public IRead(Object o, String s) {
        this.file = new File(s);
        this.object2 = o;
    }

    public IRead() {
        this.object2 = null;
    }
    
    public Object[] read() throws Exception{
        Vector v = new Vector();
        try(BufferedReader bufferedReader = new BufferedReader(new FileReader(file))){
            String Line;
            Field[] flds = this.object2.getClass().getDeclaredFields();
            
            /*J' ai pas encore tester si les attributs ont recus 
            Correctement leurs valeur respectif donc s' il y a 
            erreur cela peut provenir de cette Class -_+ */

            while((Line = bufferedReader.readLine()) != null){
                v.add(instancier(object2,Line));
            }
        }
        catch(FileNotFoundException e){
            System.out.println("le fichier n' existe pas");
            throw e;
        }
        catch(IOException e){
            e.printStackTrace();
        }
        Object[] tableaux = v.toArray();
        return tableaux;
    }

    public Object[] getValueOfField(Object o){
        Method[] m = o.getClass().getDeclaredMethods();
        Field[] f = o.getClass().getDeclaredFields();
        Object[] values = new Object[f.length];
        for(int i = 0; i<m.length ; i++){
            for(int j = 0; j<o.getClass().getDeclaredFields().length; j++){

                String s = "get" + f[j].getName().toUpperCase().charAt(0) +
                f[j].getName().valueOf(f[j].getName().toCharArray(),1,f[j].getName().toCharArray().length-1);
                if (m[i].getName().contentEquals(s)){
                    try{
                        values[j] = m[i].invoke(o);
                        
                    }catch(IllegalAccessException e){
                        System.out.println("Access denied");
                    }catch(InvocationTargetException e){
                        System.out.println("Missing Target");
                    }
                }
            }
        }
        return values;
    }

    public Object instancier(Object object3,String s) {
        Object instance = "";
        try {
            Class classe = Class.forName(object3.getClass().getName());
            instance = classe.newInstance();
            
            ArrayList<Field> fields = new ArrayList();
            for(int i = 0; i<instance.getClass().getDeclaredFields().length; i++)
                fields.add(instance.getClass().getDeclaredFields()[i]);

            String[] valeur = s.split("#!#"); 
            Method m;
            for(int i = 0; i<fields.size(); i++){
                if(fields.get(i).getType().getName().contentEquals("java.lang.String")){
                    try{
                        m = instance.getClass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), String.class);
                    } catch(NoSuchMethodException e) {
                        m = instance.getClass().getSuperclass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), String.class);
                    }
                    if(valeur[i].contentEquals("null"))
                        continue;
                    else
                        m.invoke(instance,valeur[i]);
                }
                else if(fields.get(i).getType().getName().contentEquals("int")){
                    try{
                        m = instance.getClass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), int.class);
                    } catch(NoSuchMethodException e){
                        m = instance.getClass().getSuperclass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), int.class);
                    }
                    m.invoke(instance,new Integer(valeur[i]).intValue());
                }
                else if(fields.get(i).getType().getName().contentEquals("double")){
                    try{
                        m = instance.getClass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), double.class);
                    } catch (NoSuchMethodException e) {
                        m = instance.getClass().getSuperclass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), double.class);
                    }
                    m.invoke(instance,new Double(valeur[i]).doubleValue());
                }
                else if(fields.get(i).getType().getName().contentEquals("boolean")){
                    try {
                        m = instance.getClass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), boolean.class);
                    } catch(NoSuchMethodException e) {
                        m = instance.getClass().getSuperclass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), boolean.class);
                    }
                    String bll = "";
                    if(valeur[i].contentEquals("1") || valeur[i].contentEquals("0")) {
                        bll = valeur[i].contentEquals("1") ? "true" : "false";
                    } else {
                        bll = valeur[i];
                    }
                    m.invoke(instance,new Boolean(bll).booleanValue());
                }
                else if(fields.get(i).getType().getName().contentEquals("java.util.Date")){
                    if(valeur[i].contentEquals("null")){
                        continue;
                    }

                    try{
                        m = instance.getClass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), java.util.Date.class);
                    }catch(NoSuchMethodException e) {
                        m = instance.getClass().getSuperclass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                        fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), java.util.Date.class);
                    }
                    SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
                    dateFormat.setLenient(false);
                    m.invoke(instance,dateFormat.parse(valeur[i]));
                } 
                else if(fields.get(i).getType().isArray()) {
                    if(valeur[i].contentEquals("null")){
                        continue;
                    }
                    if(fields.get(i).getType().getComponentType().getName().contentEquals("double")) {
                        String[] mini_valeur = valeur[i].split(",");
                        double[] table = new double[mini_valeur.length];
                        for(int j = 0; j<mini_valeur.length; j++) {
                            table[j] = new Double(mini_valeur[j]).doubleValue();
                        }
                        try{
                            m = instance.getClass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                            fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), double[].class);
                        } catch(NoSuchMethodException e) {
                            m = instance.getClass().getSuperclass().getDeclaredMethod("set" + fields.get(i).getName().toUpperCase().charAt(0) +
                            fields.get(i).getName().valueOf(fields.get(i).getName().toCharArray(),1,fields.get(i).getName().toCharArray().length-1), double[].class);
                        }
                        m.invoke(instance,table);
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("Valeurs invalides : " + e.getMessage(), e);
        }
        return instance;
    }

    public void range(Object[] tab, boolean asc, String field){
        int i = 0;
        Object temp;
        int tmp;
        int[] index = new int[tab.length];
        for(int q = 0; q < tab.length; q++) {
            index[q] = q;
        }
        try{
                for(i = 0; i< tab[0].getClass().getDeclaredFields().length; i++) {
                if(tab[0].getClass().getDeclaredFields()[i].getName().equals(tab[0].getClass().getDeclaredField(field).getName())){
                    break;
                }
            }
        } catch(NoSuchFieldException e){
            System.out.println("attribu inexistante");
        }
        for(int j = 0; j<tab.length; j++) {
            for(int k = j+1; k<tab.length; k++){
                if(tab[0].getClass().getDeclaredFields()[i].getType().getName().contentEquals("java.lang.String")) {
                    if(asc && getValueOfField(tab[j])[i].toString().compareTo(getValueOfField(tab[k])[i].toString()) > 0) {
                        temp = tab[j];
                        tab[j] = tab[k];
                        tab[k] = temp;
                        tmp = index[j];
                        index[j] = index[k];
                        index[k] = tmp;
                    }
                    else if(!asc && getValueOfField(tab[j])[i].toString().compareTo(getValueOfField(tab[k])[i].toString()) < 0){
                        temp = tab[k];
                        tab[k] = tab[j];
                        tab[j] = temp;
                        tmp = index[k];
                        index[k] = index[j];
                        index[j] = tmp;
                    }
                }
                else if(tab[0].getClass().getDeclaredFields()[i].getType().getName().contentEquals("int") || tab[0].getClass().getDeclaredFields()[i].getType().getName().contentEquals("double")) {
                    if(asc && new Double(getValueOfField(tab[j])[i].toString()).doubleValue() > new Double(getValueOfField(tab[k])[i].toString()).doubleValue()) {
                        temp = tab[j];
                        tab[j] = tab[k];
                        tab[k] = temp;
                        tmp = index[j];
                        index[j] = index[k];
                        index[k] = tmp;
                    }
                    else if(!asc && new Double(getValueOfField(tab[j])[i].toString()).doubleValue() < new Double(getValueOfField(tab[k])[i].toString()).doubleValue()){
                        temp = tab[k];
                        tab[k] = tab[j];
                        tab[j] = temp;
                        tmp = index[k];
                        index[k] = index[j];
                        index[j] = tmp;
                    }
                }
                else if(tab[0].getClass().getDeclaredFields()[i].getType().getName().contentEquals("java.util.Date")){
                    SimpleDateFormat formater = new SimpleDateFormat("yy-MM-dd");
                    if(asc && formater.format((Date)getValueOfField(tab[j])[i]).compareTo(formater.format((Date)getValueOfField(tab[k])[i])) > 0) {
                        temp = tab[j];
                        tab[j] = tab[k];
                        tab[k] = temp;
                        tmp = index[j];
                        index[j] = index[k];
                        index[k] = tmp;
                    }
                    else if(!asc && formater.format((Date)getValueOfField(tab[j])[i]).compareTo(formater.format((Date)getValueOfField(tab[k])[i])) < 0) {
                        temp = tab[k];
                        tab[k] = tab[j];
                        tab[j] = temp;
                        tmp = index[k];
                        index[k] = index[j];
                        index[j] = tmp;
                    }
                }
            }
        }
        //this.indices = index;
    }

    public Object[] find(String s) throws Exception{
        SimpleDateFormat formater = new SimpleDateFormat("20yy-MM-dd");
        Vector v = new Vector();
        Vector v1 = new Vector(); 
        String[] valeur = s.split("#!#");
        Object[] tableau = read();
        for(int i = 0; i<valeur.length; i++){
            for(int j = 0; j<tableau.length; j++){
                if(tableau[j].getClass().getDeclaredFields()[i].getType().getName().contentEquals("java.util.Date")) {
                    if(formater.format((Date)getValueOfField(tableau[j])[i]).compareTo(valeur[i]) == 0) {
                        v.add(tableau[j]);
                        v1.add(j);
                    }
                }
                else if(tableau[j].getClass().getDeclaredFields()[i].getType().getName().contentEquals("int")) {
                    if(new Integer(getValueOfField(tableau[j])[i].toString()).intValue() == new Integer(valeur[i]).intValue()) {
                        v.add(tableau[j]);
                        v1.add(j);    
                    }
                }
                else if(tableau[j].getClass().getDeclaredFields()[i].getType().getName().contentEquals("double")) {
                    if(new Double(getValueOfField(tableau[j])[i].toString()).doubleValue() == new Double(valeur[i]).doubleValue()) {
                        v.add(tableau[j]);
                        v1.add(j);    
                    }
                }
                else if(tableau[j].getClass().getDeclaredFields()[i].getType().getName().contentEquals("java.lang.String") && getValueOfField(tableau[j])[i].toString().toLowerCase().contains(valeur[i].toLowerCase())){
                    v.add(tableau[j]);
                    v1.add(j);
                }
            }
        }
        Object[] obj = v.toArray();
        v = new Vector();
        Object[] les_indices = v1.toArray();
        for(int i = 0; i<les_indices.length ; i++) {
            for(int j = i + 1; j<v1.size(); j++) {
                if(les_indices[i] == les_indices[j] && les_indices[j] != null) {
                    les_indices[j] = null;
                }
            }
        }
        v1 = new Vector();
        for(int i = 0 ; i<les_indices.length ; i++){
            if(les_indices[i] != null){
                v1.add(les_indices[i]);
            }
        }
        /*this.indices = new int[v1.size()];
        for(int i = 0; i<this.indices.length; i++) {
            this.indices[i] = new Integer(v1.toArray()[i].toString()).intValue();
        }*/
        System.out.println(obj.length);
        System.out.println(v.size());
        for(int i = 0; i < obj.length; i++){
            for(int j = i + 1; j < obj.length; j++){
                if (obj[i] == obj[j] && obj[j] != null) {
                   obj[j] = null;
                }
            }
        }
        for(int i = 0 ; i<obj.length ; i++){
            if(obj[i] != null){
                v.add(obj[i]);
            }
        }
        obj = v.toArray();
        return obj;
    }

    /*public int[] getIndices() {
        return this.indices;
    }*/
}