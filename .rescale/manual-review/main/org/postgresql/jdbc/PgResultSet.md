# org/postgresql/jdbc/PgResultSet.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgResultSet.scala
Verdict: S2
Coverage: original ~271 members (methods, ctor, inner classes, static helpers), port ~271; missing: none (every overload present; static helpers moved to `object PgResultSet`)

## Findings
- [S2] `getSQLXML(columnIndex: Int)` (Scala ~3928-3941) vs `getSQLXML(int)` (Java 4238-4246): the port throws `Driver.notImplemented(classOf[PgSQLXML], ...)` where pgjdbc returns `new PgSQLXML(connection, data)`. Impact: user-visible. `getObject(i)` on any `xml` column (through `internalGetObject` -> `Types.SQLXML`), `getSQLXML(..)` and `getObject(i, classOf[SQLXML])` all throw SQLFeatureNotSupportedException instead of returning a value. Marked: yes (TODO, ISS-247). The stated reason is that PgSQLXML is still an abstract skeleton and is out of scope for this slice. That is a scheduling choice, not a JVM->Native constraint, so the justification is weak. Building PgSQLXML from a String does not need an XML parser. Rated S2 because the divergence is marked, but it is the most behavior-relevant gap in this file.

All other members match the original: branch order, conditions, exception messages and SQLStates, lock scoping (`try (ResourceLock)` -> `obtain()/finally close()`), fetch/`closeRefCursor` ordering in `next()`/`isLast()`, the SQL text built in `deleteRow`/`insertRow`/`updateRow`/`refreshRow`, and the parsing and range checks in `getByte/Short/Int/Long/Float/Double/Numeric`, `toShort/Int/Long/BigDecimal/Float/Double`, `readLongValue`, `readDoubleValue`, `getFastBigDecimal` and `trimMoney`.

## Accepted adaptations
- `defaultTimeZone` and `columnNameIndexMap` widened from private to `private[jdbc]` so tests can read them without reflection (marked, no runtime change).
- `StrictMath.nextDown/nextUp` -> `Math.nextDown/nextUp` because Scala Native's javalib has no StrictMath (marked; the results are bit-identical IEEE ops).
- `return`/`break` inside loops (`updateAsciiStream`, `updateBinaryStream`, `updateCharacterStream`, `isUpdateable` PK loop) rewritten as `boundary`/`break` with the same exit semantics. `continue` in `getFastBigDecimal` became an if/else.
- Static members (`toShort`, `toInt`, `toLong`, `toBigDecimal`, `toFloat`, `toDouble`, `quotelessTableName`, `createColumnNameIndexMap`, `trimMoney`, `scaleBigDecimal`, `getFastBigDecimal`, `readLongValue`, `readDoubleValue`, `NullObject`, the BigInteger bounds, `FAST_NUMBER_FAILED`, `LOCAL_DATE_EPOCH`) moved to the companion object. This is idiomatic Scala, and visibility is equal or narrower only for private members.
- Explicit boxing (`java.lang.Integer.valueOf` etc.) where Java autoboxes. `castNonNull` was replaced with `.nn` in places where the value is already proven non-null. Constructor field initialisation was reordered after the fail-fast null checks (same observable order). Package-private members became `private[jdbc]`/`protected[jdbc]`.
