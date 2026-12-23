# org/postgresql/hostchooser/HostStatus.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/hostchooser/HostStatus.scala
Verdict: OK
Coverage: original 4 enum constants, port 4; missing: none

## Findings
None.

## Accepted adaptations
- `enum HostStatus extends java.lang.Enum[HostStatus]`: Scala 3 enums implicitly extend `java.lang.Enum`, so the explicit `extends` clause is redundant but correct and harmless — it makes the Java-interop contract explicit.
