# org/postgresql/util/ByteConverter.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ByteConverter.scala
Verdict: OK
Coverage: original 14 methods, port 14; missing: none

## Findings
None.

## Accepted adaptations
- `private static final class PositiveShorts` → `private class` inside `object ByteConverter`: no subclassing difference matters here.
- Static initializer block replaced with `Array.tabulate(n)(i => Math.pow(10,i).to{Int,Long})` and `BigInteger.TEN.pow(i)`: produces identical constant arrays.
- `do { ... } while (cond)` loops (two in `numeric(BigDecimal)`) converted to `var continueN = true; while (continueN) { ...; continueN = cond }`: semantically identical (body always executes at least once).
- `assert` statements omitted: debug-only, no production logic.
- `++weight` on `short` → `(weight + 1).toShort`: same value, explicit narrowing cast.
- `(long) (bytes[idx] & 255)` → `bytes(idx).toLong & 255`: both yield the unsigned byte value as `Long` (sign-extension cleared by the mask in both cases).
- `(short) (d / INT_TEN_POWERS[n])` casts → `.toShort` calls: same truncation semantics.
- `-1` int literal used as `Short` return in `pop()` and as `Short` argument in `push(0)`: valid in Scala 3 literal adaptation.
