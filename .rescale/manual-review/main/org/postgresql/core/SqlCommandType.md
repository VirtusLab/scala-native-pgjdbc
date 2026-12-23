# org/postgresql/core/SqlCommandType.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/SqlCommandType.scala
Verdict: OK
Coverage: original 9 enum constants, port 9; missing: none

## Findings
None.

## Accepted adaptations
- `enum SqlCommandType extends java.lang.Enum[SqlCommandType]` — standard Scala 3 / Scala Native idiom to give the enum Java-enum semantics (ordinal, name, values(), valueOf()); exact equivalent of a Java `public enum`.
