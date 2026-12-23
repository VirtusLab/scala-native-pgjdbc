# org/postgresql/core/v3/ExecuteRequest.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/ExecuteRequest.scala
Verdict: S2
Coverage: original 1 constructor + 3 fields, port 1 constructor + 3 fields; missing: none

## Findings
- [S2] Class and constructor visibility: Java declares `class ExecuteRequest` with no modifier (package-private), restricting access to `org.postgresql.core.v3`. The Scala port uses no visibility modifier, which in Scala means `public`. No comment marks this divergence. Impact: widens the API surface beyond original intent, but all current consumers are within the same package so no observable behavioral change. Marked: no.

## Accepted adaptations
- `@Nullable Portal portal` → `Portal | Null`: standard Scala 3 / Scala Native union-type encoding of nullable references.
