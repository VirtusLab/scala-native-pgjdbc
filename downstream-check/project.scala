// A user's build: scala-java-time and scala-java-locales declared before the driver, so their java.util.TimeZone,
// java.text.Normalizer etc. are the ones linked (the driver must work with them; see
// org.virtuslab.jdbc.internal.TimeZones). Links the driver as published locally by
//   sbt 'set ThisBuild / version := "0.0.0-LOCAL"' \
//     scala-native-jdbc/publishLocal scala-native-jdbc-postgres/publishLocal
// and runs against the test server (docker-compose.yml):
//   scala-cli run downstream-check
//> using scala 3.3.9
//> using platform native
//> using nativeVersion 0.5.14
//> using repository ivy2Local
//> using dep io.github.cquiroz::scala-java-time::2.7.0
//> using dep io.github.cquiroz::scala-java-locales::1.5.4
//> using dep org.virtuslab::scala-native-pgjdbc::0.0.0-LOCAL
