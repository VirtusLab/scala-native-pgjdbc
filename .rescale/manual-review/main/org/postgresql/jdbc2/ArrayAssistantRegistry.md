# jdbc2/ArrayAssistantRegistry.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc2/ArrayAssistantRegistry.scala
Verdict: S2
Coverage: original 2 methods, port 2; missing: none

## Findings
- [S2] `private val ARRAY_ASSISTANT_MAP: ConcurrentHashMap[...]` vs `private static final ConcurrentMap<...>`: the Java field is typed as the `ConcurrentMap` interface; the Scala port types it as the concrete `ConcurrentHashMap` class. The field is private, so callers never observe the declared type, and the concrete runtime type is `ConcurrentHashMap` in both cases — no behavioral difference. No comment explains the narrowing. Marked: no.

## Accepted adaptations
- Java class with all-static members converted to a Scala `object` singleton — idiomatic and behavior-equivalent.
- `@Nullable ArrayAssistant` return type expressed as `ArrayAssistant | Null` — standard Scala Native null-safety idiom.
