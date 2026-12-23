# org/postgresql/geometric/PGpolygon.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/geometric/PGpolygon.scala
Verdict: S2
Coverage: original 6 methods, port 6; missing: none

## Findings
- [S2] `class PGpolygon extends PGobject with Cloneable` vs `class PGpolygon extends PGobject implements Serializable, Cloneable`: `java.io.Serializable` is not implemented in the port. No comment explains the omission. In Scala Native, Java serialization is unavailable, so this has no observable behavioral impact, but the divergence is unmarked.

## Accepted adaptations
- `for` loops replaced by `while` loops (idiomatic Scala Native, no semantic change).
- `Nullable` annotation on field replaced by Scala 3 union type `Array[PGpoint] | Null`.
- `obj instanceof PGpolygon` replaced by Scala pattern match `case p: PGpolygon =>`.
