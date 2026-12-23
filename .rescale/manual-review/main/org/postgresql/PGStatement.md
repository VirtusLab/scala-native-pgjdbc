# org/postgresql/PGStatement.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/PGStatement.scala
Verdict: OK
Coverage: original 7 methods + 4 constants, port 7 methods + 4 constants; missing: none

## Findings
None.

## Accepted adaptations
- Interface-level `long` constants (`DATE_POSITIVE_INFINITY`, `DATE_NEGATIVE_INFINITY`, `DATE_POSITIVE_SMALLER_INFINITY`, `DATE_NEGATIVE_SMALLER_INFINITY`) moved from the `trait` body to the companion `object PGStatement`. Java interface fields are implicitly `public static final`; Scala traits have no static members, so the companion object is the only valid placement. Access pattern (`PGStatement.DATE_POSITIVE_INFINITY`) is identical from call sites.
- `@Deprecated` (no-arg, pre-Java-9 style) on `setUseServerPrepare` rendered as `@deprecated("As of build 302, replaced by setPrepareThreshold(int)", "7.3")` in Scala — equivalent, with the message text lifted from the original Javadoc.
