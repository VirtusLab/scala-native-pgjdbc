# org/postgresql/core/v3/CompositeQuery.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/CompositeQuery.scala
Verdict: OK
Coverage: original 12 methods, port 12; missing: none

## Findings
None.

## Accepted adaptations
- `getSubqueries()` returns `subqueries.asInstanceOf[Array[Query]]`: Java arrays are covariant so `SimpleQuery[]` is returned as `Query[]` without a cast; Scala arrays are invariant and require `asInstanceOf` to satisfy the return type — runtime semantics are identical (type erasure, no ArrayStoreException risk introduced that did not already exist in Java).
