package myobjects.table;

import myobjects.colonne.Colonne;
import java.lang.reflect.*;
import myobjects.writer.*;
import java.util.*;

public class Tableau {
    Colonne[] colonnes;
    Object[] objects;
    int[] display;
    String[] message = new String[2];
    String complement;
    int debut = 1;
    int fin;

    public Tableau(Object[] o) throws Exception{
        this.objects = o;
        this.complement = "";
        this.message[0] = new Integer(o.length).toString();
        this.message[1] = "default";
        this.fin = o.length;
        Field[] tabfield = o[0].getClass().getDeclaredFields();
        this.colonnes = new Colonne[tabfield.length];
        this.display = new int[colonnes.length];
        for(int i = 0; i<this.colonnes.length; i++) {
            this.colonnes[i] = new Colonne(o,tabfield[i]);
            display[i] = i;
        }
    }

    public String getNameObj() {
        return this.objects[0].getClass().getSimpleName();
    }

    public void setComplement(String s) {
        this.complement = s;
    }

    public void setmessage(boolean vf) {
        if(vf) {
            this.message[0] = "Aucun";
            this.message[1] = "danger";
        }
        else{this.message[0] = new Integer(this.objects.length).toString();this.message[1] = "default";}
    }

    public Colonne getColonne(int index) {
        return this.colonnes[index];
    }

    public void setOrdre(int[] indices) {
        Colonne[] temp = new Colonne[this.colonnes.length];
        for(int i = 0; i<indices.length; i++){
            if(indices[i]<0 || indices[i]>=this.objects[0].getClass().getDeclaredFields().length ||
             indices.length<this.objects[0].getClass().getDeclaredFields().length)
                return ;
            temp[i] = this.colonnes[indices[i]];
        }
        this.colonnes = temp;
    }

    public void setLimite(int init, int finl) {
        if(init>=this.objects.length || finl>=this.objects.length || init>finl || init<1)
            return ;
        
        this.debut = init;
        this.fin = finl + 1;
    }

    public void displayAnyway() {
        this.debut = this.debut -1;
        this.fin = this.fin-1;
    }

    public void displayAll() {
        this.debut = 0;
        this.fin = this.objects.length;
    }

    public void ColumnDisplay(int[] indices) {
        for(int i = 0; i<indices.length; i++) {
            if(indices[i]<0 || indices[i]>=this.objects[0].getClass().getDeclaredFields().length){
                return ;
            }
        }
        this.display = indices;
    }

    public void setObject(Object[] o) {
        this.objects = o;
        this.message[0] = new Integer(o.length).toString();
        for(int i = 0; i<this.colonnes.length; i++) {
            this.colonnes[i].setObject(o);
        }
    }

    public Object[] getObjects() {
        return this.objects;
    }

    public String getTable() {
        String table = "";
        String temp = "";
        for(int i = 0; i<this.display.length; i++) {
            temp += i == 0 ? "+-":"";
            for(int j = 0; j<(this.colonnes[display[i]].properDisplayTitre()).toCharArray().length; j++)
                temp += "-"; 
            temp += i==0 ? "+" : "-+";
        }
        table += temp+"\n";
        for(int i = 0; i<this.display.length; i++){
            table += i==0 ? "| "+this.colonnes[display[i]].properDisplayTitre()+ "| " : this.colonnes[display[i]].properDisplayTitre()+ "| ";
        }
        table += "\n"+temp;
        int taille = this.colonnes[0].getData().length;
        int compte = 0;
        for(int j = this.debut; j<this.fin; j++,compte++) {
            table += "\n";
            for(int i = 0; i<this.display.length; i++){
                table += i == 0? "| "+this.colonnes[display[i]].getData()[j] + " ":this.colonnes[display[i]].getData()[j] + " ";
            }
        }
        table += "\n"+temp;
        table += "\n\n"+compte+ (compte==0 || compte ==1 ? " row" : " rows");
        return table;
    }
}