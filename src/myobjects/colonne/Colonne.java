package myobjects.colonne;

import java.lang.reflect.*;
import myobjects.writer.*;
                    /*int[] rang non utiliser --> à supprimer */
public class Colonne{
    Object[] object;
    Field field;
    String titre;
    String somme;
    String moyenne;
    IRead ir;
    int index;
    boolean range;
    int[] rang;

    public Colonne(Object[] obj,Field f) throws Exception{
        this.object = obj;
        this.field = f;
        this.somme = "";
        this.moyenne = "";
        this.range = true;
        this.rang = new int[obj.length];
        for(int i = 0; i<this.rang.length; i++) {
            rang[i] = i;
        }
        this.titre = f.getName();
        this.ir = new IRead(obj[0]);
        try{
            for(int i = 0; i< this.object[0].getClass().getDeclaredFields().length; i++) {
                if(this.object[0].getClass().getDeclaredFields()[i].getName().equals(this.object[0].getClass().getDeclaredField(this.field.getName()).getName())){
                    this.index = i;
                    break;
                }
            }
        } catch(NoSuchFieldException e){
            System.out.println("l' attribut n' existe pas");
            throw e;
        }
    }

    public void setObject(Object[] o) {
        this.object = o;
    }

    public void setTitre(String s) {
        this.titre = s;
    }

    public String getColTitre() {
        return this.titre;
    }

    public String properDisplayTitre() {
        int tailleTitre = this.titre.toCharArray().length;
        for(int i = 0; i < properDisplay()-tailleTitre; i++)
            this.titre += " ";

        return this.titre;
    }

    public void setRange(boolean vf) {
        this.range = vf;
    }

    public void setRang(int[] arr) {
        int[] tmp = new int[arr.length];
        for(int i = 0; i<arr.length ;i++) {
            if(arr[i] > this.object.length || arr[i] < 0 || arr.length > this.object.length) {
                return ;
            }
            else {
                tmp[i] = arr[i];
            }
        }
        this.rang = tmp;
    }

    public Field getField() {
        return this.field;
    }

    public int properDisplay() {
        int taille = this.titre.toCharArray().length;
        for(int i = 0; i < this.object.length; i++) {
            int taille2 = this.ir.getValueOfField(this.object[i])[index].toString().toCharArray().length;
            taille = taille < taille2 ? taille2 : taille;
        }
        return taille;
    }

    public String[] getData() {
        String[] listes = new String[this.object.length];
        int j;
        int p = 0;
        for(j = 0; j<this.object.length; j++){
            int attr = this.ir.getValueOfField(this.object[j])[index].toString().toCharArray().length;
            String temp = this.ir.getValueOfField(this.object[j])[index].toString();
            for(int k = 0; k<properDisplay() - attr;k++)
                temp += " ";
            temp += "|";
            
            listes[j] = temp;
        }

        return listes;
    }
    
    public Object sum(){
        Object somme = null;
        if(this.field.getType().getName().contentEquals("int")) {
            somme = 0;
            int som = new Double(somme.toString()).intValue(); 
            for(int i = 0; i<this.object.length; i++) {
                som = som + new Double(this.ir.getValueOfField(this.object[i])[index].toString()).intValue();
            }
            somme = som;
        }
        else if(this.field.getType().getName().contentEquals("double")) {
            somme = 0;
            double som = new Double(somme.toString()).doubleValue(); 
            for(int i = 0; i<this.object.length; i++) {
                som = som + new Double(this.ir.getValueOfField(this.object[i])[index].toString()).doubleValue();
            }
            String s = String.format("%.2f",som);
            somme = new Double(s.replace(",",".")).doubleValue();
        }
        return somme;
    }


    /*public void setSum(boolean b) {
        if(b) {
            this.somme = "somme= " + sum().toString();
        } else {
            this.somme = "";
        }
    }*/

    public Object moyenne() {
        if (object.length <= 1) return "null";
        return Double.parseDouble(sum().toString()) / (object.length - 1);
    }

    public Object max() { return extremum(true); }
    public Object min() { return extremum(false); }

    private Object extremum(boolean maximum) {
        if (object.length <= 1) return "null";
        double result = Double.parseDouble(ir.getValueOfField(object[1])[index].toString());
        for (int i = 2; i < object.length; i++) {
            double value = Double.parseDouble(ir.getValueOfField(object[i])[index].toString());
            result = maximum ? Math.max(result, value) : Math.min(result, value);
        }
        return result;
    }
}
