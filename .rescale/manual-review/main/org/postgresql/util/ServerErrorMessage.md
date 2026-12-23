# org/postgresql/util/ServerErrorMessage.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ServerErrorMessage.scala
Verdict: S2
Coverage: original 15 methods, port 15; missing: none

## Findings

- [S2] `this(EncodingPredictor.DecodeResult)` Scala line 28 vs Java line 43-48: When MESSAGE is absent from the map but `serverError.encoding` is non-null, Java evaluates `mesgParts.get(MESSAGE) + GT.tr(...)` where `get` returns `null`; Java string concatenation coerces the null to `"null"`, so MESSAGE gets set to `"null(pgjdbc: autodetected...)"`. The Scala port wraps the update in `mesgParts.get(MESSAGE).foreach { msg => ... }`, so when MESSAGE is absent the whole update is silently skipped and MESSAGE remains unset. Impact: Differs from Java behaviour when a server error packet contains an encoding hint but no MESSAGE field — in practice this should not occur, but the divergence is unmarked. Marked: no

- [S2] `getNonSensitiveErrorMessage` Scala line 106 vs Java line 147: Java uses package-private access (visible only within `org.postgresql.util`). Scala uses `private[postgresql]` which widens visibility to the entire `org.postgresql` package hierarchy, including subpackages outside `util`. Impact: Minor widening of internal API surface; no public-API change, but callers in e.g. `org.postgresql.core` could access this method in Scala where they cannot in Java. Marked: no

## Accepted adaptations

- Parsing loop uses `\u0000` instead of `'\0'` — identical value, Scala idiom.
- `HashMap<Character, String>` replaced with `mutable.Map[Char, String]` — same semantics for this use case.
- Constants moved to companion object; `import ServerErrorMessage._` brings them into scope — standard Scala pattern.
- `mesgParts.get(KEY) → Option`, accessed via `.foreach`/`match`/`.orNull` throughout — idiomatic Scala replacing null-check pattern.
- `serverError.encoding.asInstanceOf[AnyRef]` passed to `GT.tr` varargs — required by Scala type system; no behaviour change.
- Parsing logic extracted into private `parseString` to allow multiple constructors calling `this()` first — standard Scala auxiliary-constructor constraint workaround.
