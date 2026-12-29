package myobjects.writer;

import java.io.*;
import java.lang.reflect.*;
import myobjects.inserable.*;
import java.text.*;

public class IWrite{
    File file;
    boolean b;

    public IWrite(String str){
        this.file = new File(str);
        this.b = true;
    }

    public void setFile(String s) {
        this.file = new File(s);
    }

    public File getFile() {
        return this.file;
    }

    public boolean InsertObject(Object o) throws Exception{
        if(!((Inserable)o).getInserer()){
            return false;
        }
        else {
            IRead ir = new IRead(o);
            Field[] fld = o.getClass().getDeclaredFields();
            DateFormat shortDateFormat = DateFormat.getDateInstance(DateFormat.SHORT);
            String s = "";
            for(int i = 0; i<fld.length; i++){
                if(fld[i].getType().getName().contentEquals("java.util.Date")){
                    s += new SimpleDateFormat("yyyy-MM-dd").format(ir.getValueOfField(o)[i]) + "#!#";
                }
                else{s = s + ir.getValueOfField(o)[i].toString()  + "#!#" ;}
            }
            write(s);
        }
        return true;
    }

    public void set_b(boolean f){
        this.b = f;
    }
    
    public void write(String s) throws Exception{
        try(BufferedWriter bufferedWriter = new BufferedWriter(new FileWriter(file, b))){
            bufferedWriter.write(s);
            bufferedWriter.newLine();
        }
        catch(IOException e){
            //e.printStackTrace();
            throw e;
        }
    }
}