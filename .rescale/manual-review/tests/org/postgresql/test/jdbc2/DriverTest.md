# test/jdbc2/DriverTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DriverTests.scala
Verdict: S1
Coverage: original 10 test methods + 1 private helper (verifyUrl) + 1 private helper (setProperty), port 21 munit tests; missing: service-URL acceptsURL checks (9 positive + 1 negative) dropped from the acceptsURL test without explicit mark

## Findings

- [S1] `acceptsURL accepts valid PostgreSQL URLs` / `acceptsURL rejects invalid URLs` vs `acceptsURL()`: The entire `Resources.with(SystemProperties(...)).execute()` block inside the original `acceptsURL` test is absent. This block contained: 9 service-URL acceptance calls via `verifyUrl` (e.g. `jdbc:postgresql://?service=driverTestService1`, service+host override, service+port+dbname override, IPv6+service, etc.) and 1 explicit rejection assertion `assertFalse(drv.acceptsURL("jdbc:postgresql://?service=driverTestService2"))`. None of these appear in the port's acceptance or rejection tests. The class-level comment marks "verifyUrl: replaced reflection-based parsing check with acceptsURL-only checks" but does not explicitly mark the removal of the service URL section from `acceptsURL`. Impact: service URL acceptance/rejection by the driver's URL parser goes untested; a bug that causes a valid service URL to be rejected (or an invalid one to be accepted) will not be caught. Marked: no.

- [S2] `acceptsURL rejects invalid URLs` vs `acceptsURL()` rejection list: `assertFalse(drv.acceptsURL("jdbc:postgresql:///?service=my data#base%1"))` is present in the original but absent from the port's rejection test. This URL has an invalid (un-encoded, whitespace-containing) service name and should be rejected purely on URL-format grounds without needing a conf file. Unmarked omission. Impact: minor gap in URL-format rejection coverage. Marked: no.

- [S2] `acceptsURL accepts valid PostgreSQL URLs` vs `acceptsURL()`: URL `jdbc:postgresql://127.0.0.1:5433/hidden?port=7777` (port-override via query param on an IP address URL) is present in the original `verifyUrl` calls but absent from the port's acceptance list. The same pattern is covered for a hostname URL (`localhost/test?port=8888`) so the gap is narrow. Unmarked. Impact: negligible but untested edge case. Marked: no.

- [S2] `connectPassword03` / `connectPassword04` vs `connectPassword03()` / `connectPassword04()`: The original uses `PGProperty.PASSWORD.set(info, ...)` to set the password key; the port uses `info.setProperty("password", ...)` directly. Functionally equivalent (PGProperty.PASSWORD's key is `"password"`), but the change is unmarked. Impact: none observable given the key matches; no behavioral divergence. Marked: no.

## Accepted adaptations

- `verifyUrl` helper removed; reflected `parseURL` calls replaced with plain `acceptsURL`-only assertions throughout — marked in class comment as "internal URL parsing is driver-specific, not JDBC API". Reflection unavailable on Scala Native.
- `connectService` and all `connectPassword` tests use `System.setProperty/clearProperty` for isolation instead of systemstubs `Resources.with(EnvironmentVariables(...), SystemProperties(...))` — marked in class comment. Systemstubs relies on JNI-level env-var mutation, unavailable on Native. Environment-variable isolation (`PGSERVICEFILE`, `PGSYSCONFDIR`) is thus not enforced during those tests, but test logic is otherwise preserved.
- `registration` test uses standard JDBC `DriverManager.deregisterDriver/registerDriver` instead of pgjdbc-internal `Driver.isRegistered()`, `Driver.deregister()`, `Driver.register()` — marked in class comment. The pgjdbc static-state flag is not tested, but DriverManager registration round-trip is covered.
- `connect with credentials in URL` uses `java.net.URLEncoder.encode` instead of pgjdbc-internal `URLCoder.encode` — semantically equivalent for the ASCII credentials used in tests.
- `connectService` split into 8 focused munit tests (4 positive + 4 negative) rather than one monolithic test; logic fully preserved.
