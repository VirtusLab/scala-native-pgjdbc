# util/Gettable.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/Gettable.scala
Verdict: S2
Coverage: original 1 methods, port 1; missing: none

## Findings
- [S2] `@targetName("gettableGet")` on `get`: The port adds a `@targetName` annotation that renames the method at the binary/native level to `gettableGet`. The original has no such renaming. No comment in the port source explains why the annotation is needed. Impact: No observable behavior change for Scala callers (they still invoke `.get(key)`), but the binary-level symbol name differs from the original. Marked: no.

## Accepted adaptations
- `V | Null` return type in place of `@Nullable V` — standard Scala 3 explicit-nulls idiom.
- `K <: AnyRef` / `V <: AnyRef` bounds in place of `K extends @NonNull Object` / `V extends @NonNull Object` — correct Scala mapping for non-null Object bounds.
