# org/postgresql/copy/CopyOut.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/copy/CopyOut.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `interface` → `trait`: idiomatic Scala equivalent.
- `byte @Nullable []` → `Array[Byte] | Null`: Scala 3 union-type nullability, semantically identical.
- `throws SQLException` → `@throws[SQLException]`: standard Scala annotation for checked exceptions.
