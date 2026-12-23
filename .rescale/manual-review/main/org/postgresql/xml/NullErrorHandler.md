# org/postgresql/xml/NullErrorHandler.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xml/NullErrorHandler.scala
Verdict: S2
Coverage: original 3 methods, port 3; missing: none

## Findings
- [S2] All three methods (`error`, `fatalError`, `warning`) throw `UnsupportedOperationException("NullErrorHandler not supported on Scala Native")` instead of being no-ops. The divergence is marked with a comment explaining XML factories are not supported on Scala Native. However, the justification is debatable: maintaining a silent no-op implementation is technically feasible on Scala Native regardless of whether XML factories exist — the two concerns are independent. The stated reason for throwing ("to surface any accidental usage") is a policy choice that inverts the class's contract from silent suppressor to active thrower. Any code path that happens to register `NullErrorHandler.INSTANCE` with an XML parser (or call these methods directly) would get an unexpected runtime exception instead of the documented silent suppression. Marked: yes.

## Accepted adaptations
- Companion object used for `INSTANCE` singleton (Scala idiom replacing Java static field) — equivalent and expected.
- Constructor made `private ()` in Scala, matching the intent of a private/controlled singleton — equivalent.
