# org/postgresql/jdbc/ArrayDecoding.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/ArrayDecoding.scala
Verdict: OK
Coverage: original 14 methods/decoders, port 14; missing: none

## Findings

None.

## Accepted adaptations

- `final class ArrayDecoding` (package-private) → `private[jdbc] object ArrayDecoding`: idiomatic Scala equivalent for a utility class with only static members; visibility is the same.
- `java.lang.reflect.Array` → `JArray` alias; explicit boxing (e.g. `java.lang.Long.valueOf(...)`) added in decoder `parseValue` overrides to satisfy Scala's typed return `AnyRef` without auto-boxing erasure issues.
- `assert` statements dropped; each is noted with a comment "Java assert (disabled by default, no -ea)…", which is correct — Java asserts are no-ops without `-ea`.
- `break` in the dimension-count inner loop inside `buildArrayList` replaced with `boundary { … break() }` — identical semantics.
- Java `continue` in `buildArrayList`'s main loop replaced with an `appendChar` boolean flag; traced branch-by-branch: each `continue` path correctly sets `appendChar = false`, and the escape-character path (which falls through to the trailing append in Java) correctly leaves `appendChar = true`. Logic is equivalent.
- Raw generic types (`ArrayDecoder` without type param) replaced with Scala wildcards (`ArrayDecoder[? <: AnyRef]`); `ArrayAssistantObjectArrayDecoder extends AbstractObjectArrayDecoder` raw → `extends AbstractObjectArrayDecoder[AnyRef]`. Both are sound adaptations.
- `@SuppressWarnings("unused")` on `hasNulls` → `@annotation.unused`. Same effect.
- OID_TO_DECODER initial capacity: `(int)(21 / .75) + 1` → `(21 / .75).toInt + 1` — identical value (29).
