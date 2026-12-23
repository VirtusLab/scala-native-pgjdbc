# org/postgresql/util/PGBinaryObject.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGBinaryObject.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` -> Scala `trait`: standard idiomatic translation, semantically identical on JVM and Scala Native.
- `@throws[SQLException]` annotation on `setByteValue` preserves the checked-exception contract of the original `throws SQLException` clause.
