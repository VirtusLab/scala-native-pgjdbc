# ssl/jdbc4/LibPQFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/jdbc4/LibPQFactory.scala
Verdict: OK
Coverage: original 3 methods (constructor, verifyHostName, verify), port 3; missing: none

## Findings
None.

## Accepted adaptations
- `verifyHostName` moved from a Java static method on the class to the Scala companion object `LibPQFactory` — standard Scala idiom for static methods; externally callable as `LibPQFactory.verifyHostName(...)` in Scala, semantically identical.
- `java.net.IDN` imported explicitly in Java; referenced inline as `java.net.IDN.toASCII(hostname)` in Scala without a top-level import — identical behavior.
- `verify` uses an early `return true` statement instead of a full if/else block — equivalent control flow.
