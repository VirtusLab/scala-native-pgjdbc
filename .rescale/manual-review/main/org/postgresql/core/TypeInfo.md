# org/postgresql/core/TypeInfo.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/TypeInfo.scala
Verdict: OK
Coverage: original 25 methods, port 25 methods; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` → Scala `trait` (idiomatic).
- `@Nullable T` → `T | Null` (Scala 3 explicit nulls idiom).
- `java.util.Iterator` imported with alias `JIterator` to avoid clash with `scala.collection.Iterator`.
- `throws SQLException` → `@throws[SQLException]` annotation on each method.
- Reserved keyword `type` escaped as `` `type` `` in parameter names.
