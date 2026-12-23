# org/postgresql/jdbc/TimestampUtils.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/TimestampUtils.scala
Verdict: S2
Coverage: original 71 methods (incl. overloads, nested types ParsedTimestamp/ParsedBinaryTimestamp/Infinity), port 71; missing: none

## Findings
- [S2] `GMT_ZONES` i == 0 branch `TimeZones.getTimeZone("GMT")` (Scala l.1540) and `UTC_TIMEZONE = TimeZones.getTimeZone(ZoneOffset.UTC)` (l.1616) vs `TimeZone.getTimeZone("GMT")` / `TimeZone.getTimeZone(ZoneOffset.UTC)`: the switch to the `TimeZones` shim has no comment at these two sites. The comment at l.1543 covers only the `else` branch. Impact: none expected. It is the same justified shim used elsewhere and resolves to GMT/UTC fixed zones. Marked: no (only by proximity)

## Accepted adaptations
- `getCalendar`: `SimpleTimeZone` replaced by `TimeZones.fixed(tzid, offsetMillis)`, because scala-java-time's TimeZone has no `getOffset(long)`. Same id and offset (marked).
- `withClientOffsetSameInstant(OffsetDateTime)` and `toBinDate`: `tz.getOffset(long)` goes through `TimeZones.of(tz).getOffset(...)` (marked).
- `parseBackendTimeZone` and the non-zero `GMT_ZONES` entries use the JDK-style `TimeZones.getTimeZone` lookup, because scala-java-time throws on IDs the JDK accepts (marked).
- `DEFAULT_TIME_ZONE_FIELD`: reflection is modelled by a `DefaultTimeZoneField` trait whose lookup throws `NoSuchFieldException`, so the fast path is always disabled. This is the same as pgjdbc on Java 9+ (marked).
- `getDefaultTz`: the cached-value return moved outside the `try` so the catch does not swallow `boundary.Break`. Equivalent (marked).
- `toOffsetTime(bytes)`: Java `break` replaced by a `mismatch` flag to avoid a nested-boundary type capture. Equivalent, including the AIOOBE for inputs shorter than 8 bytes (marked).
- `ParsedTimestamp` widened from private to `private[jdbc]` because package-private `parseDate` returns it (marked).
- Idioms: `try (ResourceLock)` becomes obtain + try/finally close; `return`/`for` become boundary/while; `instanceof` chain becomes `match`, with the final `asInstanceOf[SqlDate]` keeping ClassCastException semantics; `java.sql` types renamed via import aliases. All are behavior-preserving.
- Checked as identical: exception messages and SQLStates (BAD_DATETIME_FORMAT), the NumberFormatException texts (byte `sep` still printed as a number), infinity handling, rounding constants, and the Julian/Gregorian formulas in toJavaSecs/toPgSecs.
