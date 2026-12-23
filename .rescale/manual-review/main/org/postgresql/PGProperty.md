# org/postgresql/PGProperty.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/PGProperty.scala
Verdict: OK
Coverage: original 85 enum constants + 19 methods, port 85 + 19; missing: none

## Findings
None.

## Accepted adaptations
- Scala 3 `enum ... extends java.lang.Enum[PGProperty]` with `case X extends PGProperty(...)` replaces Java's parameterised enum constructor — identical runtime semantics.
- `static { PROPS_BY_NAME ... }` initialiser block moved to companion `object PGProperty` as a `val` — same once-on-load behaviour and duplicate-name guard.
- `@Nullable String` ↔ `String | Null` throughout; no behavioural change.
- `forName(String)` moved from enum body to companion object (Java static → Scala companion), signature unchanged.
- `Integer.parseInt(value)` auto-box return in `getInteger` expressed as `Integer.valueOf(Integer.parseInt(value))` — equivalent.
- `value.asInstanceOf[String]` casts in `getIntNoCheck` / `getInt` silence the union-null at the call site, matching the Java `@SuppressWarnings("nullness:argument")` — identical runtime risk.
- `Integer.MAX_VALUE.toString` in `UNKNOWN_LENGTH` replaces Java `Integer.toString(Integer.MAX_VALUE)` — same string `"2147483647"`.
