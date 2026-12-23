# org/postgresql/core/Oid.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Oid.scala
Verdict: OK
Coverage: original 73 constants + 2 methods (toString, valueOf), port 73 constants + 2 methods; missing: none

## Findings
None.

## Accepted adaptations
- Reflection-based map population (`Oid.class.getFields()` / `Field.getInt(null)`) replaced with an explicit `ALL_OIDS` array of `(String, Int)` pairs; marked at line 95-96. All 73 constants are listed with correct values and the same names the reflection path would have produced (field names are already uppercase, so `toUpperCase(Locale.ROOT)` is a no-op in both cases). Maps are observably identical.
- `public class Oid` → `object Oid`: standard Scala idiom for a Java utility class whose every member is static; no behavioral difference.
