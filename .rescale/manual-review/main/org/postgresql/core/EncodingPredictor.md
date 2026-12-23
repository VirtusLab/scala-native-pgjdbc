# org/postgresql/core/EncodingPredictor.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/EncodingPredictor.scala
Verdict: OK
Coverage: original 3 methods (decode, arrayContains, nested class constructors), port 6 methods (decode, tryEncoding, containsFatal, containsAnyText, arrayContains, class constructors); missing: none — originals are fully covered by the extracted helpers

## Findings
None.

## Accepted adaptations
- `decode` refactored from nested `for`+`continue`/`return` into index-based `while` loops delegating to `tryEncoding`, `containsFatal`, `containsAnyText`. Marked with a comment citing Scala Native's unwinder cost for `boundary.Break` throws (`docs/benchmark-results/2026-11-21-cpu.md`). Logic is identical: null from a helper corresponds to `continue`, non-null to `return`.
- `encoder == defaultEncoding` (Java reference equality) → `encoder eq defaultEncoding` (Scala reference equality). Equivalent.
- `encoded[0] = 'S'` (Java implicit byte narrowing) → `encoded(0) = 'S'.toByte` (explicit). Equivalent.
- `IOException` on `encode(fatalText)`: Java `continue`s to next encoding; Scala sets `encoded = null` and returns `false` from `containsFatal`, which causes `tryEncoding` to return `null` — same outer-loop effect.
- Static nested classes `DecodeResult` / `Translation` and static methods moved to companion `object EncodingPredictor`; empty `class EncodingPredictor` added for Java interop. Standard Scala idiom.
- `Translation` varargs `String... encodings` → `encodingsArgs: String*` stored via `.toArray`. Equivalent.
