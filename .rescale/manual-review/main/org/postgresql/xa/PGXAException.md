# org/postgresql/xa/PGXAException.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xa/PGXAException.scala
Verdict: OK
Coverage: original 3 constructors, port 3 (1 primary + 2 auxiliary); missing: none

## Findings
None.

## Accepted adaptations
- Primary constructor takes `String | Null` and delegates all three Java constructors through it. The third Java constructor (`PGXAException(Throwable, int)`) called `super(errorCode)` (i.e. `XAException(int)`), which leaves the message null and sets errorCode via `XAException`. The Scala port instead calls `XAException(null)` and then assigns errorCode — producing the same observable state (`errorCode` = errorCode, `getMessage()` = null, `getCause()` = cause). The comment in the port source correctly explains and marks this divergence.
