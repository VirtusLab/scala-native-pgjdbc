# org/postgresql/jdbcurlresolver/PgServiceConfParser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbcurlresolver/PgServiceConfParser.scala
Verdict: OK
Coverage: original 5 methods, port 5 (+ 1 extra testability overload `getServiceProperties(String, Environment)`); missing: none

## Findings
None.

## Accepted adaptations
- `env: Environment` constructor parameter + `getServiceProperties(String, Environment)` overload injecting the environment for testability; marked "Not in pgjdbc" at both declaration sites.
- `env.getenv(envVariableName)` replaces `System.getenv().get(envVariableName)` throughout `findPgServiceConfResourceName`; goes with the `env` injection above; marked.
- `OSUtil.getUserConfigRootDirectory(env)` replaces `OSUtil.getUserConfigRootDirectory()` for the same reason; marked (implicit via the `env` injection comment).
- `failed`/`stopProcessing` boolean flags replace the two `return null` early-exits inside `parseInputStream`'s nested `Using.resource` blocks; the port comment explains that a `boundary.Break` crossing a `Using` block would suppress a close-IOException from `BufferedReader`/`InputStreamReader`; marked.
- `boundary`/`break` replaces Java's `return` for the early-exit paths in `findPgServiceConfResourceName` and the early `return null` in `findServiceDescription`; standard Scala Native control-flow adaptation.
- `Integer.valueOf(lineNumber)` wraps the `Int` for vararg `Object[]` logger calls; required by Scala's type system, semantically identical.
