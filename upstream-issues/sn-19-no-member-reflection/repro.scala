// Title: No member reflection or dynamic proxies (by design; feature-request context)
// Status (2026-12-20): by design, not filed. AtomicReferenceFieldUpdater works since 0.5.13 (#5037); the rest still reproduces.
// Upstream: Scala Native 0.5.12 (nativelib runtime/Class.scala, javalib)
// JDK: getDeclaredField / getConstructor / Proxy.newProxyInstance / AtomicReferenceFieldUpdater.newUpdater work.
// Actual: the program compiles (scalac sees the JDK) but nativeLink reports the first three as unknown.
//   AtomicReferenceFieldUpdater was unknown on 0.5.12 too; 0.5.13 implements it (#5037), so it now links and works.
// Run: ./repro.sh   (or: scala-cli run repro.scala; scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14

import java.lang.reflect.{InvocationHandler, Method, Proxy}
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater

class Holder:
  @volatile var value: String = "x"
  // called from inside Holder so the JVM access check on the private field passes
  def updater = AtomicReferenceFieldUpdater.newUpdater(classOf[Holder], classOf[String], "value")

@main def main(): Unit =
  val f = classOf[Holder].getDeclaredField("value")
  println(s"OK: getDeclaredField -> ${f.getName}")
  val c = classOf[Holder].getConstructor()
  println(s"OK: getConstructor -> ${c.newInstance().value}")
  val h: InvocationHandler = (_: Any, m: Method, _: Array[AnyRef]) => "proxied " + m.getName
  val r = Proxy.newProxyInstance(getClass.getClassLoader, Array(classOf[Runnable]), h).asInstanceOf[Runnable]
  println(s"OK: Proxy -> ${r.toString}")
  val hh = Holder(); hh.updater.set(hh, "y")
  println(s"OK: AtomicReferenceFieldUpdater -> ${hh.value}")
