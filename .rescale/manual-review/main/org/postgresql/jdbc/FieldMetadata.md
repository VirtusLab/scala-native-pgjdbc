# org/postgresql/jdbc/FieldMetadata.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/FieldMetadata.scala
Verdict: S2
Coverage: original 7 methods/constructors, port 7; missing: none

## Findings
- [S2] `def this(columnName: String)` line 29 uses `ResultSetMetaData.columnNullableUnknown` vs Java's `PgResultSetMetaData.columnNullableUnknown`: Both resolve to `2` (the standard JDBC constant), so behavior is identical, but the substitution is not marked with a comment explaining why the reference was changed. Impact: none in practice. Marked: no.

## Accepted adaptations
- `Key` moved from inner static class to `object FieldMetadata` companion — idiomatic Scala equivalent of a Java static nested class; external callers still reference it as `FieldMetadata.Key`.
- Primary constructor made `private[jdbc]` (matching the package-private Java constructor); single-arg secondary constructor is public (matching `public FieldMetadata(String columnName)`).
- `equals(o: Any)` replaces `equals(@Nullable Object o)` — standard Scala override signature; null handling and reference-equality guard are preserved correctly.
