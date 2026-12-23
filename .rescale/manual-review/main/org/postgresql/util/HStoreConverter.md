# org/postgresql/util/HStoreConverter.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/HStoreConverter.scala
Verdict: S2
Coverage: original 6 methods, port 6; missing: none

## Findings
- [S2] `toBytes` and `toString`: Java enhanced for-each over `m.entrySet()` / `map.entrySet()` replaced with explicit `iterator()` while-loop in both methods. Behavior is identical; the adaptation is not marked with a comment. Impact: none observable. Marked: no

## Accepted adaptations
- `@Nullable String` → `String | Null` and `@Nullable Object` → `Any | Null`: idiomatic Scala 3 / Scala Native nullability representation.
- `for` loop with `break` in `appendUntilQuote` → `done` flag while-loop: boundary/break idiom correctly replaced; return value (position of closing `"`) preserved.
- `Map.Entry<?,?>` for-each → explicit `java.util.Iterator` while-loop: required because Java `Iterable` does not carry a Scala `foreach` without collection converters, which are unavailable in Scala Native.
