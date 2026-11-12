package java.util.logging

class Level private (private val name: String, private val value: Int) {
  def getName(): String = name
  def intValue(): Int = value
  override def toString(): String = name
}

object Level {
  val OFF = new Level("OFF", Int.MaxValue)
  val SEVERE = new Level("SEVERE", 1000)
  val WARNING = new Level("WARNING", 900)
  val INFO = new Level("INFO", 800)
  val CONFIG = new Level("CONFIG", 700)
  val FINE = new Level("FINE", 500)
  val FINER = new Level("FINER", 400)
  val FINEST = new Level("FINEST", 300)
  val ALL = new Level("ALL", Int.MinValue)

  def parse(name: String): Level = name match {
    case "OFF"     => OFF
    case "SEVERE"  => SEVERE
    case "WARNING" => WARNING
    case "INFO"    => INFO
    case "CONFIG"  => CONFIG
    case "FINE"    => FINE
    case "FINER"   => FINER
    case "FINEST"  => FINEST
    case "ALL"     => ALL
    case _         => new Level(name, name.toInt)
  }
}
