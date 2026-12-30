package example

import scala.scalanative.reflect.Reflect

object Main {
  def main(args: Array[String]): Unit =
    Reflect.lookupInstantiatableClass("example.Sub") match {
      case Some(c) => println(s"OK: example.Sub is registered: ${c.newInstance()}")
      case None    => println("BUG: example.Sub is not registered for reflective instantiation")
    }
}
