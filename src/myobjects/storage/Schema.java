package myobjects.storage;

import java.util.*;

/** Immutable, ordered column definitions independent of Java reflection. */
public final class Schema {
    private final List<Column> columns;

    public Schema(Column... columns) { this(Arrays.asList(columns.clone())); }

    public Schema(List<Column> columns) {
        Objects.requireNonNull(columns, "columns");
        if (columns.isEmpty() || columns.size() > StorageConstants.MAX_COLUMNS)
            throw new IllegalArgumentException("Invalid column count");
        List<Column> copy = new ArrayList<Column>(columns.size());
        Set<String> names = new HashSet<String>();
        for (Column column : columns) {
            Objects.requireNonNull(column, "column");
            if (!names.add(column.getName())) throw new IllegalArgumentException("Duplicate column name");
            copy.add(column);
        }
        this.columns = Collections.unmodifiableList(copy);
    }

    public int size() { return columns.size(); }
    public Column getColumn(int index) { return columns.get(index); }
    public List<Column> getColumns() { return columns; }

    @Override public boolean equals(Object other) {
        return other instanceof Schema && columns.equals(((Schema) other).columns);
    }

    @Override public int hashCode() { return columns.hashCode(); }
}
