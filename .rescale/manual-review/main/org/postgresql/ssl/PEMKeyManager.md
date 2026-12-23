# ssl/PEMKeyManager.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/PEMKeyManager.scala
Verdict: S2
Coverage: original 2 methods, port 2; missing: none

## Findings
- [S2] `BaseX509KeyManager.validateKeyFilePermissions(keyPath)` (Scala line 34) vs `validateKeyFilePermissions(keyPath)` (Java line 48): The Java calls the inherited instance method via virtual dispatch (`this.validateKeyFilePermissions`); the Scala calls it as a companion-object (static) method on `BaseX509KeyManager`. Any subclass of `PEMKeyManager` that overrides `validateKeyFilePermissions` would have the override called in Java but not in Scala. No comment explains this dispatch change. Impact: Polymorphism is bypassed; in practice the method is a pure utility so the runtime effect is the same, but the structural contract is altered. Marked: no

## Accepted adaptations
- `getPrivateKey`: Java for-each with `continue`/`break` rewritten as a `while (!done && it.hasNext())` loop with an `if/else if/else` chain — semantically identical.
- `getCertificateChain`: Java `try-with-resources` manually expanded into a `try/catch/finally` with suppressed-exception handling — correctly mirrors Java 7 try-with-resources semantics including suppressed exceptions.
- Explicit `return` statements inside `try` blocks (lines 65, 89) — legal Scala, functionally identical.
