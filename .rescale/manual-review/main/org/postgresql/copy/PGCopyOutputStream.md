# copy/PGCopyOutputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/copy/PGCopyOutputStream.scala
Verdict: OK
Coverage: original 17 methods, port 17; missing: none

## Findings
None.

## Accepted adaptations
- Constructor ordering restructured (private primary + four `def this` auxiliaries) because Scala secondary constructors may only delegate to earlier-defined ones; this is explained by a comment at the top of the port file.
- `close()` converted from early-return-on-null to an if-block wrapping the body — semantically identical, standard Scala idiom.
- `GT.tr` call in `write(Int)` uses `b.asInstanceOf[AnyRef]` for explicit boxing, equivalent to Java's autoboxing of `int` to `Integer`.
