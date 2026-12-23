# util/PGPropertyUtil.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGPropertyUtil.scala
Verdict: OK
Coverage: original 4 methods (convertPgPortToInt, propertiesConsistencyCheck, translatePGServiceToPGProperty, translatePGPropertyToPGService), port 4; missing: none

## Findings
None.

## Accepted adaptations
- `propertiesConsistencyCheck`: for-each loop over port strings replaced with a while-loop to avoid throwing `boundary.Break` through a closure on Scala Native; marked with a comment citing the unwinder cost.
- `PGPropertyUtil` split into an empty `class` + companion `object` to replicate Java static members; `classOf[PGPropertyUtil].getName()` produces the same logger name as the Java original.
- Return type `@Nullable Integer` expressed as `Integer | Null`; `null` returns and `Integer.valueOf(port)` are equivalent.
