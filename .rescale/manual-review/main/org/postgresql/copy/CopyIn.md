# copy/CopyIn.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/copy/CopyIn.scala
Verdict: OK
Coverage: original 4 methods, port 4; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` → Scala `trait`: idiomatic, semantically equivalent.
- Java `throws SQLException` clauses → `@throws[SQLException]` annotations: correct Scala idiom, preserves checked-exception metadata for Java interop.
- Primitive type mappings (`byte[]`→`Array[Byte]`, `int`→`Int`, `void`→`Unit`, `long`→`Long`): standard Scala Native mappings, fully faithful.
