# org/postgresql/util/PasswordUtil.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PasswordUtil.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- Java `class PasswordUtil` with static members → Scala `object PasswordUtil` (idiomatic Scala singleton)
- `ByteBuffer` nullable local variable initialized to `null` → `ByteBuffer | Null` union type (Scala Native explicit-nulls idiom)
- Java `for (int i = 0; i < limit; i++)` loop → Scala `while` loop (idiomatic Scala)
- Java `switch` with fall-through empty cases (`"on":` / `"off":` before `"scram-sha-256":`) → Scala `case "on" | "off" | "scram-sha-256" =>` alternation (idiomatic Scala, semantically identical)
- `@SuppressWarnings("DeprecatedIsStillUsed")` on method declaration → `@annotation.nowarn("cat=deprecation")` at the internal call site in `encodePassword` (Scala equivalent)
- `(char) 0` casts → `0.toChar` (idiomatic Scala)
- `(byte) 0` casts → `0.toByte` (idiomatic Scala)
