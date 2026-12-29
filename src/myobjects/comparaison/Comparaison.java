package myobjects.comparaison;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.TreeSet;

public class Comparaison
{
    private final TreeSet<Integer> mem1, mem2;
    
    public Comparaison()
    {
        mem1 = new TreeSet<Integer>();
        mem2 = new TreeSet<Integer>();
    }
    
    public static boolean deepEquals(Object obj1, Object obj2)
    {
        return new Comparaison().deepEqualsRoot(obj1, obj2);
    }
    
    private boolean deepEqualsRoot(Object obj1, Object obj2)
    {
        if (obj1 == obj2)
            return true;
        
        if (obj1 == null || obj2 == null)
            return false;
        
        Class<?> clazz = obj1.getClass();
        
        if ( !clazz.equals(obj2.getClass()))
            return false;
        
        if (clazz.isArray())
            return deepEqualsArray(obj1, obj2);
        else
            return deepEqualsFields(obj1, obj2);
    }
    
    private boolean deepEqualsFields(Object obj1, Object obj2)
    {
        Boolean mem = checkMemory(obj1, obj2);
        if (mem != null)
            return mem;
        
        for (Class<?> clazz = obj1.getClass(); clazz != null; clazz = clazz.getSuperclass())
        {
            for (Field field : clazz.getDeclaredFields())
            {
                if (Modifier.isStatic(field.getModifiers()))
                    continue;
                
                Class<?> type = field.getType();
                boolean access = field.isAccessible();
                
                try
                {
                    if ( !access)
                        field.setAccessible(true);
                    
                    if (type.isPrimitive())
                    {
                        if ( !checkPrimitive(obj1, obj2, field, type))
                            return false;
                    }
                    else
                    {
                        if ( !deepEqualsRoot(field.get(obj1), field.get(obj2)))
                            return false;
                    }
                }
                catch (Exception e)
                {
                    e.printStackTrace();
                    return false;
                }
                finally
                {
                    if ( !access)
                        field.setAccessible(false);
                }
            }
        }
        
        return true;
    }
    
    private boolean deepEqualsArray(Object obj1, Object obj2)
    {
        Boolean mem = checkMemory(obj1, obj2);
        if (mem != null)
            return mem;
        
        int length = Array.getLength(obj1);
        
        if (length != Array.getLength(obj2))
            return false;
        
        for (int i = 0; i < length; i++ )
            if ( !deepEqualsRoot(Array.get(obj1, i), Array.get(obj2, i)))
                return false;
        
        return true;
    }
    
    private Boolean checkMemory(Object obj1, Object obj2)
    {
        int hash1 = System.identityHashCode(obj1);
        if (mem1.contains(hash1))
            return obj1 == obj2;
        
        int hash2 = System.identityHashCode(obj2);
        if (mem2.contains(hash2))
            return obj1 == obj2;
        
        mem1.add(hash1);
        mem2.add(hash2);
        
        return null;
    }
    
    private static boolean checkPrimitive(Object obj1, Object obj2, Field field, Class<?> type) throws IllegalArgumentException, IllegalAccessException
    {
        if (type == int.class)
            return field.getInt(obj1) == field.getInt(obj2);
        
        if (type == char.class)
            return field.getChar(obj1) == field.getChar(obj2);
        
        if (type == boolean.class)
            return field.getBoolean(obj1) == field.getBoolean(obj2);
        
        if (type == long.class)
            return field.getLong(obj1) == field.getLong(obj2);
        
        if (type == double.class)
            return field.getDouble(obj1) == field.getDouble(obj2);
        
        if (type == float.class)
            return field.getFloat(obj1) == field.getFloat(obj2);
        
        if (type == short.class)
            return field.getShort(obj1) == field.getShort(obj2);
        
        return false;
    }
}
