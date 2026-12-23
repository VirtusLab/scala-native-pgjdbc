# org/postgresql/core/v3/ScramAuthenticator.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/ScramAuthenticator.scala
Verdict: S2
Coverage: original 7 methods, port 7; missing: none

## Findings
- [S2] `final class ScramAuthenticator` (class-level visibility) vs Java package-private class: In Java the class has no access modifier (package-private — invisible outside `org.postgresql.core.v3`). In the port the class is `final class ScramAuthenticator` (public) with only the primary constructor marked `private[v3]`. The class type is therefore referenceable from outside the `v3` package in Scala even though it cannot be constructed there. No comment marks this divergence. Impact: no behavioral change to the driver; purely a type-visibility difference.

## Accepted adaptations
- `do { } while (stream.peekChar() != 0)` → unconditional first `add()` + `while` loop in `advertisedMechanisms`: Scala 3 removed the `do-while` syntax; the rewrite is semantically identical.
- `boundary` / `break` instead of direct early `return` from inside a `try` block in `getChannelBindingData`: marked with an inline comment explaining that throwing `boundary.Break` inside `try` triggers the system unwinder on Scala Native (see the referenced benchmark doc).
- Java `assert c == 0` dropped in `advertisedMechanisms`: marked with a comment noting that Java assertions are disabled by default (`-ea` not set) so it is never executed.
- Lazy log lambda `() -> "... " + client.getScramMechanism().getName()` → `new Supplier[String] { def get() = ... }`: SAM equivalent; lazy evaluation preserved.
- Static helper methods and `BodySender` interface moved to companion object: standard Scala idiom for statics.
