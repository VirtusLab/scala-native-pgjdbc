# org/postgresql/core/v3/CopyOutImpl.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/CopyOutImpl.scala
Verdict: S2
Coverage: original 3 methods, port 3; missing: none

## Findings
- [S2] `protected[v3] def handleCopydata` vs Java `protected void handleCopydata`: In Java `protected` allows subclasses in any package to override this method. `protected[v3]` restricts visibility to code within the `v3` package only; subclasses outside `org.postgresql.core.v3` cannot override it. No comment explains the narrowing. In practice `CopyOutImpl` is an internal class and no external subclass is expected, so there is no observable behavioral change, but the divergence is unmarked. Impact: compile-time breakage for any external subclass that overrides `handleCopydata`. Marked: no

## Accepted adaptations
- `Array[Byte] | Null` union type in place of `byte @Nullable []` — standard Scala Native / explicit-nulls idiom.
- `with CopyOut` in place of `implements CopyOut` — Scala syntax.
- `private var` in place of field declaration — equivalent.
