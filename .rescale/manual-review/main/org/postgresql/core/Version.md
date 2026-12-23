# org/postgresql/core/Version.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Version.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`: idiomatic Scala equivalent, no behavioral difference.
- `int` → `Int`: standard Scala/Java primitive mapping.
