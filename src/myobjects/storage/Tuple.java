package myobjects.storage;

import java.time.LocalDate;
import java.util.Arrays;

/** Immutable row: supported values are immutable Java types or null. */
public final class Tuple {
    private final Object[] values;

    public Tuple(Object... values) {
        this.values = values.clone();
        for (Object value : this.values) {
            if (value != null && !(value instanceof Integer) && !(value instanceof Double)
                    && !(value instanceof String) && !(value instanceof LocalDate))
                throw new IllegalArgumentException("Unsupported tuple value type");
        }
    }

    public int size() { return values.length; }
    public Object get(int index) { return values[index]; }
    public Object[] toArray() { return values.clone(); }

    @Override public boolean equals(Object other) {
        return other instanceof Tuple && Arrays.equals(values, ((Tuple) other).values);
    }

    @Override public int hashCode() { return Arrays.hashCode(values); }
}
