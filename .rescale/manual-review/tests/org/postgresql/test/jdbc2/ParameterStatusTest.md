# test/jdbc2/ParameterStatusTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ParameterStatusTests.scala
Verdict: S1
Coverage: original 8 test methods, port 8; missing: none

## Findings

- [S1] `getDefaultAppName(con)` helper replaces specific expected value `"Driver Tests"` in `expectedInitialParameters`, `expectedApplicationNameWithMinVersion`, and `expectedApplicationNameWithNullMinVersion`: the assertion `assertEquals(params.get("application_name"), getDefaultAppName(con))` is tautological because `getDefaultAppName` calls `con.asInstanceOf[PGConnection].getParameterStatus("application_name")` on the same connection whose `getParameterStatuses()` map is `params` — both sides read the same driver state, so the assertion passes vacuously regardless of what value the driver holds. The original verified the concrete string `"Driver Tests"` that TestUtil injects; the port can no longer catch regressions where the application_name is not set or is set to a wrong value. Impact: three tests lose their ability to detect incorrect application_name initialization. Marked: yes (comment at lines 26–29 of the port explains that TestUtil does not set "Driver Tests").

## Accepted adaptations

- `@DisabledIfServerVersionBelow("9.0")` → `assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0), ...)` in munit; equivalent skip semantics.
- Early-return-on-version-check inside test body → `assume(...)` guard; equivalent skip semantics.
- `tearDown()` → `afterEach` munit lifecycle hook; equivalent.
- `transactionalParametersCommon()` refactored from zero-arg (using class field `con`) to `(con: Connection, defaultAppName: String)`; avoids mutable class state, logic preserved. The `defaultAppName` parameter is captured before the transaction begins, so post-rollback and post-autocommit assertions (`assertEquals(..., defaultAppName)`) remain meaningful (not tautological).
- `Logger` field omitted; no behavioral impact.
- `MatcherAssert.assertThat(..., StringStartsWith.startsWith("ISO"))` → `assert(params.get("DateStyle").startsWith("ISO"), ...)` using munit; equivalent assertion.
