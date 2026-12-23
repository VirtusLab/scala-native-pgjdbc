// Link check: java.text.DateFormat instance members (parse, setTimeZone, setLenient, getCalendar, ...)
// are all commented out in scala-java-locales' DateFormat.scala:9-27. (format(Date) is left out here:
// it exists only on SimpleDateFormat and fails for another reason, see link-simpledateformat.scala.)
// scala-java-time is added only so that java.util.TimeZone/Calendar resolve.
// JVM prints: parsed=true calendar=true
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
//> using dep io.github.cquiroz::scala-java-locales::1.6.0
//> using dep io.github.cquiroz::scala-java-time::2.11.0

import java.text.*
import java.util.TimeZone

@main def linkDateFormat(): Unit =
  val df: DateFormat = new SimpleDateFormat("yyyy-MM-dd")
  df.setTimeZone(TimeZone.getTimeZone("UTC"))
  df.setLenient(false)
  println(s"parsed=${df.parse("2026-07-02") != null} calendar=${df.getCalendar != null}")
