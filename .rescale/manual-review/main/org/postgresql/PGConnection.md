# org/postgresql/PGConnection.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/PGConnection.scala
Verdict: OK
Coverage: original 26 members (25 abstract methods + 1 default method), port 26; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`: idiomatic Scala equivalent.
- `default void alterUserPassword` uses try-with-resources for `stmt` and `rs`; port uses explicit `try/finally` + `.close()` with identical cleanup order and semantics.
- `encryptionType` parameter (reassignable in Java) replaced by `var encType` local (Scala parameters are `val`); logic identical.
- `encType.nn` replaces implicit non-null assumption after null-check: safe Scala Native nullable adaptation.
- `java.sql.{ResultSet, Statement}` not explicitly imported in Scala; types are inferred from method return values, no import required.
- `java.sql.Array` aliased as `SQLArray` to avoid conflict with Scala's `scala.Array`.
