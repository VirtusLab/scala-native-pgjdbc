# org/postgresql/copy/CopyManager.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/copy/CopyManager.scala
Verdict: S2
Coverage: original 10 methods, port 10; missing: none

## Findings
- [S2] `object CopyManager { val DEFAULT_BUFFER_SIZE }` vs `static final int DEFAULT_BUFFER_SIZE`: Java declares this constant with no access modifier (package-private). Scala companion object members are public by default, making it accessible outside `org.postgresql.copy`. No observable behavior change, but the visibility widening is unmarked. Impact: negligible in practice; external code could now read the constant. Marked: no

## Accepted adaptations
- Constructor parameter `connection: BaseConnection` replaces `private final BaseConnection connection` field — Scala captures it as a private synthetic field when referenced in the class body; semantically equivalent.
- `while ((buf = cp.readFromCopy()) != null)` refactored to explicit read-before-loop + read-at-end-of-loop — standard Scala idiom for avoiding assignment-in-condition; logic is identical.
- `copyOut(sql).nn` / `copyIn(sql).nn` — Java would throw NPE on the same path (null op passes through the type check then fails on the first method call); `.nn` preserves that NPE-on-null contract.
- `CopyIn | Null`, `CopyOut | Null`, `CopyDual | Null` return types — faithful representation of the Java nullable returns under Scala 3 explicit nulls.
