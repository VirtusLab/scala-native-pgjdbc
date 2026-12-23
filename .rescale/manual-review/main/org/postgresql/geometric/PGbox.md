# org/postgresql/geometric/PGbox.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/geometric/PGbox.scala
Verdict: S2
Coverage: original 9 methods, port 9; missing: none

## Findings
- [S2] `class PGbox extends PGobject with PGBinaryObject with Cloneable` vs Java `implements PGBinaryObject, Serializable, Cloneable`: `java.io.Serializable` is not in the Scala port's trait list. No comment explains the omission. If any code performs a runtime `isInstanceOf[Serializable]` check on a `PGbox` instance, or if the driver serializes PG type objects over a Java ObjectStream, this diverges. Marked: no

## Accepted adaptations
- `castNonNull(this.point).asInstanceOf[Array[PGpoint]]` in `toBytes`: necessary because Scala's `castNonNull` returns `T | Null` erased to `AnyRef`; the cast to `Array[PGpoint]` is a Scala type-system formality with no runtime behavior change.
- `equals` uses Scala pattern matching (`obj match { case p: PGbox => ... case _ => false }`) in place of Java `instanceof` + cast — semantically identical.
- `clone` uses a local `copied` variable instead of re-reading `newPGbox.point` on every iteration; since `newPGbox.point = copied` is set before the loop, both approaches mutate the same array object — equivalent.
- Constructors reordered to satisfy Scala's primary-constructor requirement (no-arg body in class body, secondaries as `def this`); observable behavior is unchanged.
