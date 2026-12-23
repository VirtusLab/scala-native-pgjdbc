# org/postgresql/PGRefCursorResultSet.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/PGRefCursorResultSet.scala
Verdict: OK
Coverage: original 1 method, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`: idiomatic Scala equivalent, no behavioral difference.
- `@Nullable String` (Checker Framework annotation) → `String | Null`: correct Scala 3 / Scala Native encoding of nullable return type.
- `@Deprecated` (bare Java annotation) → `@deprecated("As of 8.0 …", "8.0")`: Scala deprecation annotation requires explicit message and since-version; the message faithfully reproduces the Javadoc `@deprecated` text from the original.
