// scala-java-time 2.11.0 (Scala Native 0.5.12): java.util.TimeZone diverges from the JDK.
// Status (2026-12-20): not filed; still reproduces on scala-java-time 2.11.0 (latest) with Scala Native 0.5.13.
//
// JDK behaviour:
//   - TimeZone.getTimeZone("Nonexistent/Zone") returns the "GMT" zone (it never throws).
//   - TimeZone.getDefault follows the TZ environment variable (here TZ=Europe/Warsaw).
//   - Zones carry DST rules: for Europe/Warsaw in July, getOffset(t) = 7200000 and
//     inDaylightTime(date) = true; useDaylightTime = true; getDSTSavings = 3600000.
// scala-java-time 2.11.0:
//   - getTimeZone(String) calls ZoneId.of, which throws ZoneRulesException for unknown IDs.
//   - getTimeZone builds a fixed-offset SimpleTimeZone(rawOffset, id): DST is lost.
//   - TimeZone has no getOffset(Long), inDaylightTime, useDaylightTime, getDSTSavings at all
//     (commented out in java/util/TimeZone.scala). link-check.scala calls them: the Native linker reports
//     "can't call D9getOffsetjiEO on java.util.SimpleTimeZone" etc. and the binary throws UndefinedBehaviorError.
//   - getDefault now honours TZ (SystemTimeZone, new in 2.10/2.11) when tzdb is on the classpath.
//
// Run: ./repro.sh   (runs this file on the JVM and on Scala Native with TZ=Europe/Warsaw,
//                   then links link-check.scala on Scala Native)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14
//> using dep io.github.cquiroz::scala-java-time::2.11.0
//> using dep io.github.cquiroz::scala-java-time-tzdb::2.11.0

import java.util.TimeZone

@main def repro(): Unit =
  val d = TimeZone.getDefault
  println(s"TZ=${System.getenv("TZ")} TimeZone.getDefault.getID=${d.getID}")
  if d.getID == "Europe/Warsaw" then println("OK: default zone follows TZ")
  else println(s"BUG: default zone is ${d.getID}, expected Europe/Warsaw")

  val unknown =
    try TimeZone.getTimeZone("Nonexistent/Zone").getID
    catch case e: Exception => s"threw ${e.getClass.getName}: ${e.getMessage}"
  if unknown == "GMT" then println("OK: getTimeZone(\"Nonexistent/Zone\") -> GMT")
  else println(s"BUG: getTimeZone(\"Nonexistent/Zone\") $unknown (JDK returns GMT)")

  val w = TimeZone.getTimeZone("Europe/Warsaw")
  println(s"getTimeZone(\"Europe/Warsaw\"): class=${w.getClass.getName} rawOffset=${w.getRawOffset}")
