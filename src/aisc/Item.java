package aisc;

import java.util.Objects;

/** lookup entry: the value bound to SQL and text user sees. */
public final class Item {
    public final Object id;
    public final String label;

    public Item(Object id, String label) {
        this.id = id;
        this.label = label;
    }

    @Override public String toString() { return label; }

    @Override public boolean equals(Object o) {
        return o instanceof Item && Objects.equals(((Item) o).id, id);
    }

    @Override public int hashCode() { return Objects.hashCode(id); }
}
