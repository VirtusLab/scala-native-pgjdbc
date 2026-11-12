package javax.naming

trait Name extends Cloneable with java.io.Serializable with Comparable[AnyRef] {
  def size(): Int
  def isEmpty(): Boolean
  def get(posn: Int): String
}
