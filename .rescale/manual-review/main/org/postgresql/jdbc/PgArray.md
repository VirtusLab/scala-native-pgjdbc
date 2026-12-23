# jdbc/PgArray.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgArray.scala
Verdict: S3
Coverage: original 21 public/protected + 7 private members, port 21 + 7; missing: none

## Findings

- [S3] Static initializer → companion object: Java `static { ArrayAssistantRegistry.register(...) }` runs at class-load time; Scala forces the companion object initialiser by calling `PgArray.ensureAssistantsRegistered()` from the primary constructor, which has the same effect but defers registration to first instantiation rather than first class reference. Marked with comment in source.

- [S3] `toString()` return type: Java declares `@Nullable String`; Scala declares `String` and returns `fieldString.asInstanceOf[String]`, which passes `null` through at runtime. No semantic difference (callers that check for null still receive null), but the Scala type contract silently widens. Marked with comment `// Java returns a @Nullable String here`.

- [S3] `assert arraySupport != null` in `toString()` removed: Java asserts are disabled by default (`-ea` required); the port comments out the assertion. Behaviour is identical. Marked with comment.

- [S3] `castNonNull(fieldString)` in `getResultSetImpl` → bare `fieldString` reference: both are annotation-only casts with no runtime check; NPE semantics identical. Marked with comment `// castNonNull: no check`.

- [S3] `castNonNull(getConnection().getTypeInfo().getPGType(elementOID))` in `getBaseTypeName()` → `.asInstanceOf[String]` with comment `// castNonNull: no check`. Equivalent at runtime.

- [S3] `for` loops throughout → `while` loops: idiomatic Scala Native style, logic unchanged.

- [S3] `private static calcRemainingDataLength` → companion-object `private def calcRemainingDataLength`: semantically equivalent (no instance state used).

## Accepted adaptations

- Companion object body replaces Java `static {}` block; constructor call to `ensureAssistantsRegistered()` forces one-time initialisation.
- Java disabled `assert` dropped with explanatory comment.
- `@Nullable String` return from `toString()` expressed via `asInstanceOf[String]` cast with comment.
- Checker-Framework `castNonNull` calls replaced by direct references with comments noting no runtime check is added.
- `for`-loop → `while`-loop throughout; purely idiomatic.
- `private static` helper moved to companion object.
