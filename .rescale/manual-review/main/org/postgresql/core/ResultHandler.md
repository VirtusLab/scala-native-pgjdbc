# org/postgresql/core/ResultHandler.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/ResultHandler.scala
Verdict: OK
Coverage: original 8 methods, port 8; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable ResultCursor cursor` → `ResultCursor | Null`: idiomatic Scala Native nullable encoding.
- `@Nullable SQLException` / `@Nullable SQLWarning` return types → `SQLException | Null` / `SQLWarning | Null`: same encoding.
- `throws SQLException` → `@throws[SQLException]`: standard Scala checked-exception annotation.
- `java.util.List` → `java.util.List as JList`: alias to avoid name collision, no behavioral difference.
