package aisc;

import java.util.ArrayList;
import java.util.List;

/**
 * Describes one table the app can create / search / update / delete.
 *
 * The list query is built as:
 *   listSelect + " WHERE (" + searchExpr + ") ILIKE ?"
 *              [+ " AND " + filterExpr + " = ?"] + groupBy + orderBy
 * and its first columns must be the key columns, in key order.
 */
public final class EntityDef {

    public final String title;
    public final String table;
    public final String description;
    public final List<Field> fields = new ArrayList<>();

    public String listSelect;
    public String searchExpr;
    public String searchHint = "Search";
    public String filterLabel;
    public String filterExpr;
    public String[] filterChoices;
    public String groupBy = "";
    public String orderBy = "";

    public EntityDef(String title, String table, String description) {
        this.title = title;
        this.table = table;
        this.description = description;
    }

    public EntityDef add(Field f) { fields.add(f); return this; }

    public List<Field> keyFields() {
        List<Field> k = new ArrayList<>();
        for (Field f : fields) if (f.key) k.add(f);
        return k;
    }

    public boolean hasEditableNonKey() {
        for (Field f : fields) if (!f.key) return true;
        return false;
    }

    public String listSql(boolean withFilter) {
        StringBuilder sb = new StringBuilder(listSelect);
        sb.append("\nWHERE (").append(searchExpr).append(") ILIKE ?");
        if (withFilter && filterExpr != null) sb.append("\n  AND ").append(filterExpr).append(" = ?");
        if (!groupBy.isEmpty()) sb.append("\n").append(groupBy);
        if (!orderBy.isEmpty()) sb.append("\n").append(orderBy);
        sb.append("\nLIMIT 2000");
        return sb.toString();
    }
}
