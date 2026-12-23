# org/postgresql/jdbc/StatementCancelState.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/StatementCancelState.scala
Verdict: OK
Coverage: original 4 enum constants, port 4; missing: none

## Findings
None.

## Accepted adaptations
- Java package-private `enum` → Scala `private[jdbc]` enum: correct idiomatic equivalent.
