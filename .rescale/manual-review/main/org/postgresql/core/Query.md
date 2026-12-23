# org/postgresql/core/Query.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Query.scala
Verdict: OK
Coverage: original 11 methods, port 11; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable ParameterList` / `@Nullable SqlCommand` / `@Nullable Map` / `Query @Nullable []` → `ParameterList | Null` / `SqlCommand | Null` / `JMap[String, Integer] | Null` / `Array[Query] | Null`: standard Scala 3 explicit-nulls encoding of checker-framework nullability annotations.
- `java.util.Map` imported as `JMap` to avoid shadowing Scala's `Map` — cosmetic alias, no semantic change.
