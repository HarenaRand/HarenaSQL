package myobjects.storage;

import java.util.Objects;

/** A named, nullable column in the binary schema. */
public final class Column {
    private final String name;
    private final ColumnType type;

    public Column(String name, ColumnType type) {
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_]*"))
            throw new IllegalArgumentException("Invalid column name");
        this.name = name;
        this.type = Objects.requireNonNull(type, "type");
    }

    public String getName() { return name; }
    public ColumnType getType() { return type; }

    @Override public boolean equals(Object other) {
        if (!(other instanceof Column)) return false;
        Column column = (Column) other;
        return name.equals(column.name) && type == column.type;
    }

    @Override public int hashCode() { return 31 * name.hashCode() + type.hashCode(); }
}
