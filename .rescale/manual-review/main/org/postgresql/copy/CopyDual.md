# copy/CopyDual.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/copy/CopyDual.scala
Verdict: OK
Coverage: original 0 methods (empty interface), port 0; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` → Scala `trait` (idiomatic Scala 3 equivalent).
- Java multiple-interface syntax `extends CopyIn, CopyOut` → Scala `extends CopyIn with CopyOut` (correct Scala syntax).
