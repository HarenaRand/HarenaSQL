package myobjects.dual;
public class Dual {
    String resultat;

    public Dual(String res) {
        this.resultat = res;
    }

    public Dual() {
        this.resultat = null;
    }

    public void setResultat(String res){
        this.resultat = res;
    }

    public String getResultat() {
        return this.resultat;
    }
}