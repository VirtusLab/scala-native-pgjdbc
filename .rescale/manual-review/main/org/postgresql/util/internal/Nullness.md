# util/internal/Nullness.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/internal/Nullness.scala
Verdict: S3
Coverage: original 2 methods, port 2; missing: none

## Findings
- [S3] `assert` statements commented out: Both overloads omit the null-guard assert. Marked with inline comment "Java assert (disabled by default, no -ea), not executed". Since Java asserts require `-ea` and are disabled in production, omitting them preserves identical runtime behaviour. Scala's `assert()` always fires, so a direct port would change semantics, making the omission the correct choice. Marked: yes.

## Accepted adaptations
- `class Nullness` (Java static util class) → `object Nullness` (Scala companion-object idiom): standard Scala idiom for static methods, no behaviour change.
- Checker Framework nullness annotations (`@Nullable`, `@NonNull`, `@EnsuresNonNull`, `@Pure`) dropped: annotation-processor-only, no runtime effect.
- `assert` statements omitted with explanatory comments: Java assert is a no-op without `-ea`; Scala's `assert` always evaluates, so the omission preserves identical production behaviour.
