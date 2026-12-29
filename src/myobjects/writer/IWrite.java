package myobjects.writer;

import java.io.*;
import java.lang.reflect.*;
import myobjects.inserable.*;
import java.text.*;
import java.nio.file.*;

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

    /** Replace a complete table only after all records have been serialized. */
    public void replaceObjects(Object[] rows) throws Exception {
        if (rows.length == 0) throw new IOException("Missing internal table record");
        String internalRecord;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            internalRecord = reader.readLine();
        }
        if (internalRecord == null) throw new IOException("Missing internal table record");
        Path target = file.toPath().toAbsolutePath();
        Path temporary = Files.createTempFile(target.getParent(), ".harenasql-", ".tmp");
        try {
            IWrite writer = new IWrite(temporary.toString());
            writer.write(internalRecord);
            for (int i = 1; i < rows.length; i++) {
                if (!writer.InsertObject(rows[i])) throw new IOException("Record cannot be written");
            }
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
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