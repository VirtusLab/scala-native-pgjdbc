# org/postgresql/geometric/PGline.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/geometric/PGline.scala
Verdict: S2
Coverage: original 10 methods, port 10; missing: none

## Findings

- [S2] class declaration: `Serializable` removed from class declaration (`class PGline extends PGobject with Cloneable` vs `implements Serializable, Cloneable`). No comment marks this omission. Java serialization is unavailable on Scala Native so the drop is expected, but it is not explained in the port source. Impact: code that checks `instanceof Serializable` or relies on serialized `PGline` payloads would behave differently; negligible in practice on Scala Native. Marked: no

- [S2] `setValue(double,double,double,double)` renamed to `setCoords` in the port (Scala line 82). No comment explains the rename. The method is private so there is no external API change, and all call sites inside the class are updated correctly. Impact: none observable. Marked: no

## Accepted adaptations

- `isNull` field renamed to `_isNull` with an `override def isNull(): Boolean = _isNull` to avoid clashing with `PGobject.isNull()` inherited method; marked with a comment in the port (lines 32–41).
- `PGpoint | Null` / `PGlseg | Null` union-null types used instead of `@Nullable` annotations — idiomatic Scala Native nullability.
- `java.lang.Double.compare` / `java.lang.Double.doubleToLongBits` called explicitly; equivalent to Java's static `Double.*` calls.
