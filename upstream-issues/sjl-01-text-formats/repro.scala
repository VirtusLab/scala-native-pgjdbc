// scala-java-locales 1.6.0 (Scala Native 0.5.12): java.text.Format / DateFormat / SimpleDateFormat are incomplete.
// Status (2026-12-20): not filed; still reproduces on scala-java-locales 1.6.0 (latest) with Scala Native 0.5.13.
//
// This file (links and runs) shows the two runtime-visible divergences:
//   - java.text.Format is not java.io.Serializable (JDK: it is), see java/text/Format.scala:5.
//   - DateFormat.getDateTimeInstance() calls getDateInstance(DEFAULT) (java/text/DateFormat.scala:86), so it
//     returns a date-only pattern (JDK en-US: "MMM d, y, h:mm:ss a").
// The other claims are link-time gaps, one program each (compile fine against the JDK, fail nativeLink):
//   - link-clone.scala:            Format has no public clone() -> "Unknown method java.text.Format.clone()"
//   - link-dateformat.scala:       DateFormat instance members (parse, setLenient, setTimeZone, getCalendar)
//                                  are commented out (DateFormat.scala:9-27)
//   - link-simpledateformat.scala: SimpleDateFormat.format(Date) calls Date.getYear & co. that javalib lacks,
//                                  so it never links; its G/Y/w/... branches are `???` anyway (:46-67)
//
// Run: ./repro.sh   (each program on the JVM, then on Scala Native)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
//> using dep io.github.cquiroz::scala-java-locales::1.6.0

import java.text.{DateFormat, SimpleDateFormat}
import java.util.Locale

@main def repro(): Unit =
  Locale.setDefault(Locale.US)
  val sdf = new SimpleDateFormat("yyyy-MM-dd")
  val ser = (sdf: Any).isInstanceOf[java.io.Serializable]
  println(if ser then "OK: java.text.Format is Serializable" else "BUG: java.text.Format is not Serializable")
  val dt = DateFormat.getDateTimeInstance().asInstanceOf[SimpleDateFormat].toPattern
  val d = DateFormat.getDateInstance().asInstanceOf[SimpleDateFormat].toPattern
  println(s"getDateInstance() pattern=\"$d\" getDateTimeInstance() pattern=\"$dt\"")
  println(if dt != d then "OK: getDateTimeInstance() includes a time part"
          else "BUG: getDateTimeInstance() returns the date-only pattern")
