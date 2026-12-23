// Link check: java.text.Format.clone() is public on the JDK; scala-java-locales' Format has none.
// JVM prints: cloned: true true
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
//> using dep io.github.cquiroz::scala-java-locales::1.6.0

import java.text.*

// A JDK-style Format subclass whose clone() calls super.clone(), as JDK code (e.g. pgjdbc) does.
class MyFormat extends Format:
  def format(obj: AnyRef, sb: StringBuffer, pos: FieldPosition): StringBuffer = sb.append(obj)
  def parseObject(s: String, pos: ParsePosition): AnyRef = s
  override def clone(): AnyRef = super.clone()

@main def linkClone(): Unit =
  val f: Format = new MyFormat
  val df: Format = new SimpleDateFormat("yyyy")
  println(s"cloned: ${f.clone() ne f} ${df.clone() ne df}")
