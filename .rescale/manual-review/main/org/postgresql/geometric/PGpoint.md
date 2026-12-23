# geometric/PGpoint.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/geometric/PGpoint.scala
Verdict: S2
Coverage: original 17 methods (3 constructors + 14), port 17; missing: none

## Findings
- [S2] class declaration omits `Serializable` vs `implements PGBinaryObject, Serializable, Cloneable`: The Scala port mixes in `PGBinaryObject with Cloneable` but drops `java.io.Serializable` with no comment explaining the omission. Impact: Java object serialization of a `PGpoint` instance would fail at runtime if attempted; no wire-protocol behavior is affected. Marked: no

## Accepted adaptations
- `isNull` public field replaced by `private var _isNull` + `override def isNull(): Boolean` + `def isNull_=`: clash with `PGobject.isNull()` in Scala; clearly commented.
- `setLocation(Point p)` retained via `java.awt.Point` shim with an explanatory comment about no `java.desktop` module in Scala Native javalib.
- All `(double)` / `(int)` casts replaced by `.toDouble` / `.toInt` — idiomatic Scala, semantically identical.
- `(int)(v1 ^ v2 ^ …)` replaced by `.toInt` in `hashCode` — identical truncation behavior.
