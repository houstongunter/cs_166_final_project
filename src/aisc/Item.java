package aisc;


/** lookup entry, value bound to SQL and text user sees */
public final class Item {
    public final Object id;
    public final String label;

    public Item(Object id, String label) {
        this.id = id;
        this.label = label;
    }

    @Override public String toString() { return label; }
}
