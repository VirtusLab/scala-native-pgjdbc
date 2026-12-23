// Link check for scala-java-time 2.11.0 on Scala Native 0.5.12: DST-related TimeZone members
// type-check against the JDK but do not exist in scala-java-time, so nativeLink fails.
// On the JVM this prints: offset=7200000 inDST=true useDST=true dstSavings=3600000
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
//> using dep io.github.cquiroz::scala-java-time::2.11.0
//> using dep io.github.cquiroz::scala-java-time-tzdb::2.11.0

import java.util.{Date, TimeZone}

@main def linkCheck(): Unit =
  val w = TimeZone.getTimeZone("Europe/Warsaw")
  val july = 1783000000000L // 2026-07-02T... UTC, Warsaw is on CEST (+02:00)
  println(s"offset=${w.getOffset(july)} inDST=${w.inDaylightTime(new Date(july))} " +
    s"useDST=${w.useDaylightTime} dstSavings=${w.getDSTSavings}")
