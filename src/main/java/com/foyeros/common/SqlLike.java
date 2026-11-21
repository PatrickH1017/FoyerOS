package com.foyeros.common;

/** Helps build safe "contains" searches for SQL's LIKE, which treats % and _ as wildcards. */
public final class SqlLike {

    private SqlLike() {
    }

    /**
     * Wraps typed text as a "contains" pattern, turning the characters that mean "wildcard" into plain
     * characters. Use with: ILIKE :pattern ESCAPE '\'. Blank text gives null, meaning "do not filter".
     */
    public static String contains(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String escaped = query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
